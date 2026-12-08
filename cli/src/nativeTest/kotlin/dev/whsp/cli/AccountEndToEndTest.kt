package dev.whsp.cli

import dev.whsp.client.AccountClient
import dev.whsp.client.configureWhsp
import dev.whsp.core.MinVersions
import dev.whsp.core.TopicKind
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import dev.whsp.server.Clock
import dev.whsp.server.RateLimit
import dev.whsp.server.ServerConfig
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `login`, `topics`, `pub` and `sub` by name, and `logout`, against a real whsp server with the test playing the browser. */
class AccountEndToEndTest {

    /** A browser that hands the page `whsp login` opens to the test. */
    private class FakeBrowser : Browser {
        val opened = CompletableDeferred<String>()

        override fun open(url: String) {
            opened.complete(url)
        }
    }

    private fun configEnv(dir: String) = mapOf("XDG_CONFIG_HOME" to dir)

    /** Runs `whsp login` and approves it from [web]; the CLI's run. */
    private suspend fun login(http: HttpClient, server: String, dir: String, web: WebAccount, vararg extra: String): CliRun = coroutineScope {
        val browser = FakeBrowser()
        val run = async {
            runCli(http, "login", "--server", server, *extra, env = configEnv(dir), browser = browser, sleep = { delay(10) })
        }
        web.approve(withTimeout(10_000) { browser.opened.await() })
        withTimeout(10_000) { run.await() }
    }

    @Test
    fun `login through a browser approval writes a private session that whoami shows without its secrets`() = withRelay { http, relay ->
        withTempDir { dir ->
            val web = WebAccount.signUp(http, relay.url)
            val run = login(http, relay.url, dir, web, "--name", "ci box")
            assertEquals(ExitCode.OK, run.code, run.err.joinToString("\n"))
            assertEquals(listOf("Signed in as alice@example.com on ${relay.url} (0 topics)"), run.out)
            assertTrue(run.err.any { it.trim().startsWith("${relay.url}/app/pair?code=") }, run.err.joinToString("\n"))

            assertEquals("700".toInt(8), modeOf("$dir/whsp"))
            assertEquals("600".toInt(8), modeOf("$dir/whsp/session.json"))
            val session = cliJson.decodeFromString<Session>(readText("$dir/whsp/session.json"))
            assertEquals(web.accountId, session.accountId)
            assertEquals("ci box", session.deviceName)

            val whoami = runCli(http, "whoami", env = configEnv(dir))
            assertEquals(listOf("email   alice@example.com", "server  ${relay.url}", "device  ci box"), whoami.out)
            val printed = (run.out + run.err + whoami.out + whoami.err).joinToString("\n")
            assertFalse(printed.contains(session.token))
            assertFalse(printed.contains(session.vaultDataKey))
        }
    }

    @Test
    fun `login refuses while a session is already there`() = withRelay { http, relay ->
        withTempDir { dir ->
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            val again = runCli(http, "login", "--server", relay.url, env = configEnv(dir))
            assertEquals(ExitCode.REFUSED, again.code)
            assertTrue(again.err.single().contains("run 'whsp logout' first"), again.err.single())
        }
    }

    @Test
    fun `a pairing nobody approves expires and login says to start again`() {
        var offsetMs = 0L
        withRelay(clock = { Clock.System.nowMs() + offsetMs }) { http, relay ->
            withTempDir { dir ->
                val browser = FakeBrowser()
                val run = coroutineScope {
                    val login = async { runCli(http, "login", "--server", relay.url, env = configEnv(dir), browser = browser, sleep = { delay(10) }) }
                    withTimeout(10_000) { browser.opened.await() }
                    offsetMs = 11 * 60_000L
                    withTimeout(10_000) { login.await() }
                }
                assertEquals(ExitCode.REFUSED, run.code)
                assertTrue(run.err.last().contains("expired before it was approved"), run.err.last())
                assertNull(modeOf("$dir/whsp/session.json"))
            }
        }
    }

    @Test
    fun `topics added from the cli publish and subscribe by name`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)

            val add = runCli(http, "topics", "add", "alerts", env = env)
            assertEquals(ExitCode.OK, add.code, add.err.joinToString("\n"))
            assertTrue(add.out.single().startsWith("Added 'alerts' (topic "), add.out.single())
            assertEquals(listOf("alerts"), web.vault().second.topics.map { it.name }, "the browser sees the cli's topic")

            val list = runCli(http, "topics", env = env)
            assertTrue(list.out[0].startsWith("NAME"))
            assertTrue(list.out[1].startsWith("alerts"))
            assertFalse(list.out.joinToString("\n").contains("whsp_sec_"), "secret keys only with --keys")
            val publisher = runCli(http, "topics", "key", "alerts", env = env)
            assertEquals(listOf("WHSP_SERVER=${relay.url}"), publisher.out.filter { it.startsWith("WHSP_SERVER=") })
            assertTrue(publisher.out.last().startsWith("WHSP_PUB_KEY=whsp_pub_"), publisher.out.last())
            assertFalse(publisher.out.joinToString("\n").contains("whsp_sec_"))
            val reader = runCli(http, "topics", "key", "alerts", "--secret", env = env)
            assertTrue(reader.out.last().startsWith("WHSP_SEC_KEY=whsp_sec_"), reader.out.last())
            assertTrue(reader.err.single().contains("reads every message"))

            assertEquals(ExitCode.OK, runCli(http, "pub", "ALERTS", "--title", "Disk", "91% full", env = env).code)
            val sub = runCli(http, "sub", "alerts", "--once", "--json", env = env)
            assertEquals(ExitCode.OK, sub.code, sub.err.joinToString("\n"))
            val line = Json.parseToJsonElement(sub.out.single()).jsonObject
            assertEquals("alerts", line.getValue("topic").jsonPrimitive.content)
            assertEquals("91% full", line.getValue("body").jsonPrimitive.content)

            val missing = runCli(http, "pub", "nope", "hi", env = env)
            assertEquals(ExitCode.REFUSED, missing.code)
            assertTrue(missing.err.single().contains("no topic called 'nope'"))
        }
    }

    @Test
    fun `a webhook topic added from the cli prints its url which rotate replaces`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)

            val add = runCli(http, "topics", "add", "door", "--webhook", env = env)
            assertEquals(ExitCode.OK, add.code, add.err.joinToString("\n"))
            val url = add.out.last()
            assertTrue(url.startsWith("${relay.url}/v1/hook/whsp_hook_"), url)
            val stored = web.vault().second.topics.single()
            assertEquals("webhook" to url.substringAfterLast('/'), stored.kind to stored.webhookToken, "the browser sees its kind and token")

            val list = runCli(http, "topics", env = env)
            assertTrue(list.out[0].startsWith("NAME") && "KIND" in list.out[0], list.out[0])
            assertTrue(list.out[1].split(Regex(" +")).let { it[1] == "webhook" && it.last() == "-" }, list.out[1])
            assertEquals(listOf(url), runCli(http, "topics", "url", "door", env = env).out)
            val posted = http.post(url) { setBody(TextContent("""{"title":"Door","body":"Opened"}""", ContentType.Application.Json)) }
            assertEquals(202, posted.status.value)
            val sub = runCli(http, "sub", "door", "--once", "--json", env = env)
            assertEquals("Opened", Json.parseToJsonElement(sub.out.single()).jsonObject.getValue("body").jsonPrimitive.content)

            val rotated = runCli(http, "topics", "url", "door", "--rotate", env = env)
            assertEquals(ExitCode.OK, rotated.code, rotated.err.joinToString("\n"))
            val newUrl = rotated.out.single()
            assertTrue(newUrl != url && newUrl.startsWith("${relay.url}/v1/hook/whsp_hook_"), newUrl)
            assertEquals(newUrl.substringAfterLast('/'), web.vault().second.topics.single().webhookToken, "kept in the vault")
            assertEquals(404, http.post(url) { setBody(TextContent("Hi", ContentType.Text.Plain)) }.status.value)

            val pub = runCli(http, "pub", "door", "hi", env = env)
            assertEquals(ExitCode.REFUSED, pub.code)
            assertTrue(pub.err.single().contains("is a webhook topic"), pub.err.single())
            assertEquals(ExitCode.REFUSED, runCli(http, "topics", "key", "door", env = env).code)
            assertEquals(ExitCode.OK, runCli(http, "topics", "add", "alerts", env = env).code)
            val sealedUrl = runCli(http, "topics", "url", "alerts", env = env)
            assertEquals(ExitCode.REFUSED, sealedUrl.code)
            assertTrue(sealedUrl.err.single().contains("is a sealed topic"), sealedUrl.err.single())

            // A flag goes only with its own action, rather than being ignored.
            val misplaced = runCli(http, "topics", "add", "garage", "--rotate", env = env)
            assertEquals(ExitCode.USAGE, misplaced.code)
            assertTrue(misplaced.err.any { "--rotate goes with topics url" in it }, misplaced.err.joinToString("\n"))
            assertEquals(ExitCode.USAGE, runCli(http, "topics", "url", "door", "--webhook", env = env).code)
            assertEquals(ExitCode.USAGE, runCli(http, "topics", "rm", "door", "--secret", env = env).code)
            assertEquals(listOf("door", "alerts"), web.vault().second.topics.map { it.name }, "nothing was added")
        }
    }

    @Test
    fun `a url the vault holds and the server never heard of is given to it by topics url`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            val first = runCli(http, "topics", "add", "door", "--webhook", env = env).out.last()

            // A new URL saved in the vault whose call to the server failed, as a rotate cut off between the two leaves it; and a topic
            // saved whose registration never arrived.
            val saved = WhspCrypto.newWebhookToken()
            val unregistered = WhspCrypto.generateTopicKeyPair()
            val orphan = WhspCrypto.newWebhookToken()
            val (_, vault) = web.vault()
            val changed = vault.copy(
                topics = vault.topics.map { it.copy(webhookToken = saved) } + VaultTopic(
                    topicId = unregistered.topicId,
                    name = "garage",
                    publicKey = unregistered.publicKey,
                    privateKey = unregistered.privateKey,
                    createdAtMs = 1,
                    kind = TopicKind.WEBHOOK,
                    webhookToken = orphan,
                ),
            )
            web.putVaultJson(cliJson.encodeToString(changed))
            assertEquals(404, http.post(hookUrl(relay, saved)) { setBody(TextContent("Hi", ContentType.Text.Plain)) }.status.value)

            assertEquals(listOf(hookUrl(relay, saved)), runCli(http, "topics", "url", "door", env = env).out)
            assertEquals(202, http.post(hookUrl(relay, saved)) { setBody(TextContent("Hi", ContentType.Text.Plain)) }.status.value)
            assertEquals(404, http.post(first) { setBody(TextContent("Hi", ContentType.Text.Plain)) }.status.value, "the old one stopped")
            assertEquals(listOf(hookUrl(relay, orphan)), runCli(http, "topics", "url", "garage", env = env).out)
            assertEquals(202, http.post(hookUrl(relay, orphan)) { setBody(TextContent("Hi", ContentType.Text.Plain)) }.status.value)
        }
    }

    @Test
    fun `sub with no topic follows every unmuted topic and says which each message is from`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            listOf("alerts", "backups").forEach { assertEquals(ExitCode.OK, runCli(http, "topics", "add", it, env = env).code) }
            assertEquals(ExitCode.OK, runCli(http, "pub", "alerts", "stored", env = env).code)

            val console = RecordingConsole()
            val run = coroutineScope {
                val sub = async { runCli(http, "sub", "--limit", "2", env = env, console = console) }
                withTimeout(10_000) { while (console.out.isEmpty()) delay(10) }
                assertEquals(ExitCode.OK, runCli(http, "pub", "backups", "live", env = env).code)
                withTimeout(10_000) { sub.await() }
            }
            assertEquals(ExitCode.OK, run.code, run.err.joinToString("\n"))
            assertTrue(run.out[0].endsWith("  alerts | stored"), run.out[0])
            assertTrue(run.out[1].endsWith("  backups | live"), run.out[1])
        }
    }

    @Test
    fun `a topic added while another device writes the vault is retried and keeps both`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)

            // The browser writes the vault between the cli's read and its write, once: the cli's first write meets 409.
            var raced = 0
            val racing = HttpClient { configureWhsp(clientFor(emptyList())) }
            racing.plugin(HttpSend).intercept { request ->
                if (raced == 0 && request.method == HttpMethod.Put && request.url.buildString().substringBefore('?').endsWith("/v1/account/vault")) {
                    raced++
                    web.addTopic("from-web")
                }
                execute(request)
            }
            try {
                val add = runCli(racing, "topics", "add", "from-cli", env = env)
                assertEquals(ExitCode.OK, add.code, add.err.joinToString("\n"))
            } finally {
                racing.close()
            }
            assertEquals(1, raced)
            assertEquals(listOf("from-web", "from-cli"), web.vault().second.topics.map { it.name })
        }
    }

    @Test
    fun `a vault that keeps changing gives up after a bounded number of tries`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)

            var raced = 0
            val racing = HttpClient { configureWhsp(clientFor(emptyList())) }
            racing.plugin(HttpSend).intercept { request ->
                if (request.method == HttpMethod.Put &&
                    request.url.buildString().substringBefore('?').endsWith("/v1/account/vault")
                ) {
                    web.addTopic("web-${raced++}")
                }
                execute(request)
            }
            val add = try {
                runCli(racing, "topics", "add", "from-cli", env = env)
            } finally {
                racing.close()
            }
            assertEquals(ExitCode.REFUSED, add.code)
            assertTrue(add.err.single().contains("kept changing"), add.err.single())
            assertEquals(Vault.MAX_TRIES, raced)
        }
    }

    @Test
    fun `rm asks first and removes only on yes`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            assertEquals(ExitCode.OK, runCli(http, "topics", "add", "alerts", env = env).code)

            val no = runCli(http, "topics", "rm", "alerts", env = env, stdin = "n\n")
            assertEquals(ExitCode.REFUSED, no.code)
            assertTrue(no.err.first().startsWith("Remove 'alerts'"))
            assertEquals(1, web.vault().second.topics.size)

            assertEquals(ExitCode.OK, runCli(http, "topics", "rm", "alerts", env = env, stdin = "y\n").code)
            assertEquals(0, web.vault().second.topics.size)

            assertEquals(ExitCode.OK, runCli(http, "topics", "add", "backups", env = env).code)
            val yes = runCli(http, "topics", "rm", "backups", "--yes", env = env)
            assertEquals(ExitCode.OK, yes.code)
            assertTrue(yes.err.isEmpty())
            assertEquals(0, web.vault().second.topics.size)
        }
    }

    @Test
    fun `logout revokes the token on the server and deletes the session`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            val token = cliJson.decodeFromString<Session>(readText("$dir/whsp/session.json")).token

            val run = runCli(http, "logout", env = env)
            assertEquals(ExitCode.OK, run.code, run.err.joinToString("\n"))
            assertEquals(listOf("Signed out of ${relay.url}"), run.out)
            assertNull(modeOf("$dir/whsp/session.json"))
            val revoked = http.get("${relay.url}/v1/account/vault") { header(HttpHeaders.Authorization, "Bearer $token") }
            assertEquals(401, revoked.status.value)

            assertEquals(ExitCode.REFUSED, runCli(http, "whoami", env = env).code)
            assertEquals(listOf("whsp: not signed in"), runCli(http, "logout", env = env).err)
        }
    }

    @Test
    fun `a revoked token tells the user to sign in again`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            val session = cliJson.decodeFromString<Session>(readText("$dir/whsp/session.json"))
            AccountClient(http, session.serverUrl).logout(session.token)

            val run = runCli(http, "topics", env = env)
            assertEquals(ExitCode.REFUSED, run.code)
            assertTrue(run.err.single().contains("(invalid_token): run 'whsp login --force' to sign in again"), run.err.single())
            assertEquals(ExitCode.OK, runCli(http, "logout", env = env).code, "logout of a revoked token just deletes the file")
        }
    }

    @Test
    fun `a machine given one topic's keys publishes and reads with no session`() = withRelay { http, relay ->
        withTempDir { dir ->
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            assertEquals(ExitCode.OK, runCli(http, "topics", "add", "alerts", env = configEnv(dir)).code)
            fun envOf(run: CliRun) = run.out.filter { '=' in it && !it.startsWith("#") }.associate { it.substringBefore('=') to it.substringAfter('=') }
            val publisher = envOf(runCli(http, "topics", "key", "alerts", env = configEnv(dir)))
            val reader = envOf(runCli(http, "topics", "key", "alerts", "--secret", env = configEnv(dir)))

            withTempDir { elsewhere ->
                assertEquals(ExitCode.OK, runCli(http, "pub", "from cron", env = publisher + configEnv(elsewhere)).code)
                val sub = runCli(http, "sub", "--once", env = reader + configEnv(elsewhere))
                assertEquals(ExitCode.OK, sub.code, sub.err.joinToString("\n"))
                assertTrue(sub.out.single().endsWith("  from cron"), sub.out.single())
            }
        }
    }

    @Test
    fun `sub delete removes what it shows from the relay`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            assertEquals(ExitCode.OK, runCli(http, "topics", "add", "alerts", env = env).code)
            listOf("one", "two").forEach { assertEquals(ExitCode.OK, runCli(http, "pub", "alerts", it, "--ttl", "1h", env = env).code) }

            val first = runCli(http, "sub", "alerts", "--once", "--delete", env = env)
            assertEquals(ExitCode.OK, first.code, first.err.joinToString("\n"))
            assertEquals(2, first.out.size)
            assertTrue(first.err.isEmpty(), first.err.joinToString("\n"))
            assertEquals(emptyList(), runCli(http, "sub", "alerts", "--once", env = env).out)
        }
    }

    @Test
    fun `sub streams past the removal of what it deleted and says nothing of it`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            assertEquals(ExitCode.OK, runCli(http, "topics", "add", "alerts", env = env).code)
            assertEquals(ExitCode.OK, runCli(http, "pub", "alerts", "first", env = env).code)

            // The stored message comes with `synced` after it, and deleting it sends `removed`: neither is a message to show.
            val console = RecordingConsole()
            val run = coroutineScope {
                val sub = async { runCli(http, "sub", "alerts", "--json", "--delete", "--limit", "2", env = env, console = console) }
                withTimeout(10_000) { while (console.out.isEmpty()) delay(10) }
                assertEquals(ExitCode.OK, runCli(http, "pub", "alerts", "second", env = env).code)
                withTimeout(10_000) { sub.await() }
            }
            assertEquals(ExitCode.OK, run.code, run.err.joinToString("\n"))
            assertEquals(listOf("first", "second"), run.out.map { Json.parseToJsonElement(it).jsonObject.getValue("body").jsonPrimitive.content })
            assertTrue(run.err.isEmpty(), run.err.joinToString("\n"))
            assertEquals(emptyList(), runCli(http, "sub", "alerts", "--once", env = env).out)
        }
    }

    @Test
    fun `a lifetime longer than the server keeps is shortened and pub says so`() = withRelay(config = ServerConfig(maxTtlSeconds = 86_400)) { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            assertEquals(ExitCode.OK, runCli(http, "topics", "add", "alerts", env = env).code)
            val shortened = runCli(http, "pub", "alerts", "hi", "--ttl", "3d", env = env)
            assertEquals(ExitCode.OK, shortened.code)
            assertTrue(shortened.out.single().startsWith("published "), shortened.out.joinToString())
            assertEquals(listOf("whsp: this server keeps a message 24 h at most, so it's kept that long, not 3 d"), shortened.err)
            val within = runCli(http, "pub", "alerts", "hi", "--ttl", "12h", env = env)
            assertEquals(ExitCode.OK to emptyList(), within.code to within.err)
        }
    }

    @Test
    fun `a topic past the cap of the server is refused with the cap in words`() = withRelay(config = ServerConfig(maxTopics = 1)) { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            assertEquals(ExitCode.OK, runCli(http, "topics", "add", "alerts", env = env).code)
            val refused = runCli(http, "topics", "add", "backups", env = env)
            assertEquals(ExitCode.REFUSED, refused.code)
            assertEquals(
                "whsp: this account has 1 topic, the most this server lets it hold: remove one ('whsp topics rm <name>') to add another (topic_limit)",
                refused.err.last(),
            )
            // Refused before it reached the vault: the account still lists only the first.
            val listed = runCli(http, "topics", env = env).out
            assertTrue(listed.any { "alerts" in it } && listed.none { "backups" in it }, listed.joinToString("\n"))

            // A webhook topic is saved first; refused for certain, it comes out of the vault again.
            val webhook = runCli(http, "topics", "add", "door", "--webhook", env = env)
            assertEquals(ExitCode.REFUSED, webhook.code)
            assertTrue(webhook.err.last().endsWith("(topic_limit)"), webhook.err.last())
            assertEquals(listOf("alerts"), web.vault().second.topics.map { it.name })
        }
    }

    @Test
    fun `a webhook topic whose registration got no answer stays in the vault and topics url finishes it`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)

            // The server takes the registration, but its answer never arrives.
            val cut = HttpClient { configureWhsp(clientFor(emptyList())) }
            cut.plugin(HttpSend).intercept { request ->
                val call = execute(request)
                val path = request.url.buildString().substringBefore('?')
                if (request.method == HttpMethod.Put && "/v1/account/topics/" in path) throw IOException("connection reset")
                call
            }
            val add = try {
                runCli(cut, "topics", "add", "door", "--webhook", env = env)
            } finally {
                cut.close()
            }
            assertEquals(ExitCode.REFUSED, add.code)
            assertTrue(add.err.last().endsWith("'door' is saved in your vault; 'whsp topics url 'door'' finishes adding it"), add.err.last())
            val kept = web.vault().second.topics.single()
            assertEquals("door" to TopicKind.WEBHOOK, kept.name to kept.kind, "never removed while the server may hold it")

            val url = runCli(http, "topics", "url", "door", env = env)
            assertEquals(ExitCode.OK, url.code, url.err.joinToString("\n"))
            assertEquals(listOf(hookUrl(relay, assertNotNull(kept.webhookToken))), url.out)
            assertEquals(202, http.post(url.out.single()) { setBody(TextContent("Hi", ContentType.Text.Plain)) }.status.value)
        }
    }

    @Test
    fun `a webhook topic a server wanting a newer cli refused stays in the vault and topics url finishes it`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)

            relay.updateRequired = true
            val add = runCli(http, "topics", "add", "door", "--webhook", env = env)
            assertEquals(ExitCode.REFUSED, add.code)
            assertTrue(add.err.last().endsWith("'door' is saved in your vault; 'whsp topics url 'door'' finishes adding it"), add.err.last())
            val kept = web.vault().second.topics.single()
            assertEquals("door" to TopicKind.WEBHOOK, kept.name to kept.kind, "a too old cli says nothing about the topic")

            relay.updateRequired = false
            val url = runCli(http, "topics", "url", "door", env = env)
            assertEquals(ExitCode.OK, url.code, url.err.joinToString("\n"))
            assertEquals(listOf(hookUrl(relay, assertNotNull(kept.webhookToken))), url.out)
            assertEquals(202, http.post(url.out.single()) { setBody(TextContent("Hi", ContentType.Text.Plain)) }.status.value)
        }
    }

    @Test
    fun `a message past the daily cap is refused until the next utc day`() = withRelay(config = ServerConfig(dailyMessages = 1)) { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            assertEquals(ExitCode.OK, runCli(http, "topics", "add", "alerts", env = env).code)
            assertEquals(ExitCode.OK, runCli(http, "pub", "alerts", "first", env = env).code)
            val refused = runCli(http, "pub", "alerts", "second", env = env)
            assertEquals(ExitCode.REFUSED, refused.code)
            val line = refused.err.single()
            assertTrue(line.startsWith("whsp: this account's topics have sent their 1 message for today: sending works again in "), line)
            assertTrue(line.endsWith(", when the next day starts (UTC) (daily_limit)"), line)
        }
    }

    @Test
    fun `the cli keeps vault fields it does not know when it writes`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            web.putVaultJson(
                """{"version":1,"updated_at_ms":1,"theme":"paper","topics":[{"topic_id":"AAAAAAAAAAAAAAAAAAAAAA","name":"from-web",""" +
                    """"public_key":"whsp_pub_x","private_key":"whsp_sec_x","created_at_ms":1,"color":"#ff0000"}]}""",
            )
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            assertEquals(ExitCode.OK, runCli(http, "topics", "add", "from-cli", env = env).code)
            assertEquals(ExitCode.OK, runCli(http, "topics", "rm", "from-cli", "--yes", env = env).code)
            assertEquals(ExitCode.OK, runCli(http, "topics", "mute", "from-web", env = env).code)

            val vault = web.vaultJson()
            assertEquals("paper", vault.getValue("theme").jsonPrimitive.content)
            val topic = vault.getValue("topics").jsonArray.single().jsonObject
            assertEquals("#ff0000", topic.getValue("color").jsonPrimitive.content)
            assertEquals("true", topic.getValue("muted").jsonPrimitive.content)
        }
    }

    @Test
    fun `mute and unmute save to the vault and sub with no topic leaves a muted topic out`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            listOf("alerts", "backups").forEach { assertEquals(ExitCode.OK, runCli(http, "topics", "add", it, env = env).code) }

            val mute = runCli(http, "topics", "mute", "BACKUPS", env = env)
            assertEquals(ExitCode.OK, mute.code, mute.err.joinToString("\n"))
            assertEquals("Muted 'backups': 'whsp sub' with no topic leaves it out", mute.out.single())
            assertEquals(listOf(false, true), web.vault().second.topics.map { it.muted }, "the browser sees it muted")
            assertTrue(runCli(http, "topics", env = env).out.any { it.startsWith("backups (muted)") })
            assertEquals("'backups' was already muted", runCli(http, "topics", "mute", "backups", env = env).out.single())

            assertEquals(ExitCode.OK, runCli(http, "pub", "alerts", "to alerts", env = env).code)
            assertEquals(ExitCode.OK, runCli(http, "pub", "backups", "to backups", env = env).code)
            val all = runCli(http, "sub", "--once", env = env)
            assertEquals(ExitCode.OK, all.code, all.err.joinToString("\n"))
            assertEquals(listOf("alerts | to alerts"), all.out.map { it.substringAfter("  ") })
            val named = runCli(http, "sub", "backups", "--once", env = env)
            assertTrue(named.out.single().endsWith("to backups"), "a muted topic named on the command line is still read")

            val unmute = runCli(http, "topics", "unmute", "backups", env = env)
            assertEquals(ExitCode.OK, unmute.code, unmute.err.joinToString("\n"))
            assertEquals("Unmuted 'backups'", unmute.out.single())
            assertEquals(listOf(false, false), web.vault().second.topics.map { it.muted })
            assertEquals("'backups' wasn't muted", runCli(http, "topics", "unmute", "backups", env = env).out.single())

            val missing = runCli(http, "topics", "mute", "nope", env = env)
            assertEquals(ExitCode.REFUSED, missing.code)
            assertTrue(missing.err.single().contains("no topic called 'nope'"), missing.err.single())
        }
    }

    @Test
    fun `a vault a newer whsp wrote asks for an update and is never written`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            // The shared vector: an account whose vault a newer client sealed, version one past this one's.
            val vectors = protocolVectors()
            val newer = vectors.getValue("newer_vault_vector").jsonObject
            val account = vectors.getValue("account_vector").jsonObject
            val vaultDataKey = WhspAccountCrypto.decodeKeyBase64Url(account.getValue("vault_data_key").jsonPrimitive.content)
            val topic = newer.getValue("known_vault").jsonObject.getValue("topics").jsonArray.single().jsonObject
            val name = topic.getValue("name").jsonPrimitive.content
            val web = WebAccount.signUp(http, relay.url, vaultDataKey = vaultDataKey)
            web.registerTopic(topic.getValue("topic_id").jsonPrimitive.content)
            // Signed in before a newer whsp saved the vault, as an outdated CLI would be.
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            web.putEncryptedVault(newer.getValue("encrypted_vault").jsonPrimitive.content)
            val before = web.encryptedVault()

            val uses = listOf(
                listOf("topics"),
                listOf("topics", "key", name),
                listOf("pub", name, "hi"),
                listOf("sub", name, "--once"),
                listOf("topics", "add", "another"),
                listOf("topics", "rm", name, "--yes"),
                listOf("topics", "mute", name),
            )
            val line = "whsp: this whsp ($VERSION) is too old for ${relay.url}, where this vault was saved by a newer whsp: " +
                "update it with 'brew upgrade whsp'"
            uses.forEach { use ->
                val run = runCli(http, *use.toTypedArray(), env = env, upgradeAdvice = "update it with 'brew upgrade whsp'")
                assertEquals(ExitCode.REFUSED, run.code, use.joinToString(" "))
                assertEquals(listOf(line), run.err, use.joinToString(" "))
            }
            // Signing in again is refused the same way, and keeps no session for a vault it couldn't use.
            val again = login(http, relay.url, dir, web, "--force")
            assertEquals(ExitCode.REFUSED, again.code)
            assertEquals(
                "whsp: this whsp ($VERSION) is too old for ${relay.url}, where this vault was saved by a newer whsp: " +
                    "download it from https://whsp.dev/update",
                again.err.last(),
            )
            // A topic's own key needs no vault, and still works.
            val key = topic.getValue("public_key").jsonPrimitive.content
            assertEquals(ExitCode.OK, runCli(http, "pub", "--server", relay.url, "--pub", key, "still works").code)
            val after = web.encryptedVault()
            assertEquals(before.revision, after.revision, "nothing was saved")
            assertEquals(before.encryptedVault, after.encryptedVault)
        }
    }

    @Test
    fun `a whsp under the server's minimum says how to update it`() = withRelay(config = ServerConfig(minVersions = MinVersions(cli = "99.0.0"))) {
            http,
            relay,
        ->
        val keys = WhspCrypto.generateTopicKeyPair()
        val advice = "update it with 'sudo dnf upgrade whsp-cli'"
        val pub = runCli(http, "pub", "--server", relay.url, "--pub", keys.publicKey, "hi", upgradeAdvice = advice)
        assertEquals(ExitCode.REFUSED, pub.code)
        assertEquals(listOf("whsp: this whsp ($VERSION) is too old for ${relay.url}, which needs 99.0.0 or later: $advice"), pub.err)
        // The topic socket's handshake names it too: its close carries no version, and `sub` ends rather than reconnecting.
        val sub = runCli(http, "sub", "--server", relay.url, "--sec", keys.privateKey, upgradeAdvice = advice)
        assertEquals(ExitCode.REFUSED, sub.code)
        assertEquals(listOf("whsp: this whsp ($VERSION) is too old for ${relay.url}: $advice"), sub.err)
        val version = runCli(http, "--version")
        assertEquals(ExitCode.OK to listOf("whsp $VERSION"), version.code to version.out, "what needs no server keeps working")
    }

    @Test
    fun `a rate limited login says how long to wait`() = withRelay { http, relay ->
        withTempDir { dir ->
            // Pairing starts are limited per address; the test and the cli share 127.0.0.1.
            val start = """{"cli_public_key":"${WhspAccountCrypto.generatePairingKeyPair().publicKey}","device_name":"x"}"""
            repeat(RateLimit.PAIRING_START.requests) {
                http.post("${relay.url}/v1/auth/device/start") { setBody(TextContent(start, ContentType.Application.Json)) }
            }
            val run = runCli(http, "login", "--server", relay.url, "--no-browser", env = configEnv(dir))
            assertEquals(ExitCode.REFUSED, run.code)
            assertTrue(Regex("""^whsp: too many requests from this address: try again in \d+ s \(rate_limited\)$""").matches(run.err.last()), run.err.last())
        }
    }

    @Test
    fun `login force replaces a sign-in and revokes the old token`() = withRelay { http, relay ->
        withTempDir { dir ->
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            val old = cliJson.decodeFromString<Session>(readText("$dir/whsp/session.json")).token

            val again = login(http, relay.url, dir, web, "--force", "--name", "renamed")
            assertEquals(ExitCode.OK, again.code, again.err.joinToString("\n"))
            assertTrue(again.err.last().endsWith("its token is revoked"), again.err.last())
            val now = cliJson.decodeFromString<Session>(readText("$dir/whsp/session.json"))
            assertEquals("renamed", now.deviceName)
            val revoked = http.get("${relay.url}/v1/account/vault") { header(HttpHeaders.Authorization, "Bearer $old") }
            assertEquals(401, revoked.status.value)
            assertEquals(ExitCode.OK, runCli(http, "topics", env = configEnv(dir)).code)
        }
    }

    @Test
    fun `whoami check asks the server whether the sign-in still works`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            val ok = runCli(http, "whoami", "--check", env = env)
            assertEquals(ExitCode.OK, ok.code, ok.err.joinToString("\n"))
            assertEquals("status  signed in (the server accepts this device)", ok.out.last())

            val session = cliJson.decodeFromString<Session>(readText("$dir/whsp/session.json"))
            AccountClient(http, session.serverUrl).logout(session.token)
            val revoked = runCli(http, "whoami", "--check", env = env)
            assertEquals(ExitCode.REFUSED, revoked.code)
            assertTrue(revoked.err.single().contains("invalid_token"), revoked.err.single())
            assertEquals(ExitCode.OK, runCli(http, "whoami", env = env).code, "without --check it reads only the file")
        }
    }

    @Test
    fun `removing a topic stops its keys working everywhere`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            assertEquals(ExitCode.OK, runCli(http, "topics", "add", "alerts", env = env).code)
            val publishKey = runCli(http, "topics", "key", "alerts", env = env).out.last().substringAfter('=')
            assertEquals(ExitCode.OK, runCli(http, "pub", "--server", relay.url, "--pub", publishKey, "before", env = env).code)

            assertEquals(ExitCode.OK, runCli(http, "topics", "rm", "alerts", "--yes", env = env).code)
            val after = runCli(http, "pub", "--server", relay.url, "--pub", publishKey, "after", env = env)
            assertEquals(ExitCode.REFUSED, after.code)
            assertTrue(after.err.single().endsWith("(unknown_topic)"), after.err.single())
        }
    }

    private fun hookUrl(relay: LocalRelay, token: String) = "${relay.url}/v1/hook/$token"
}
