package dev.whsp.cli

import dev.whsp.core.MinVersions
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import dev.whsp.server.ServerConfig
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** What a whsp too old for its server or its vault says, against a real whsp server (design/force-update.md). */
class UpdateEndToEndTest {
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
}
