package dev.whsp.cli

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.TopicNameProblem
import dev.whsp.client.TopicNames
import dev.whsp.client.Unreachable
import dev.whsp.client.VaultChange
import dev.whsp.client.VaultSnapshot
import dev.whsp.core.TopicKind
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspCrypto
import kotlin.coroutines.cancellation.CancellationException

/**
 * `whsp topics`: lists, adds, removes, mutes and unmutes the topics in the signed-in account's vault, and hands one topic's key to a
 * machine that should only send to it or only read it (`key`). A topic is sealed (senders seal with its publish key) or, made with
 * `--webhook`, a webhook topic, which takes posts to its URL (`url`, which `--rotate` replaces) and is sealed by the server. A change is written with `expected_revision`, so one made on another device at
 * the same time is kept, not overwritten ([Vault]).
 *
 * A new topic is registered to the account before it goes into the vault, and leaves the vault before it's unregistered, so every
 * topic in the vault is one the relay carries.
 */
class Topics(private val vault: Vault, private val server: String, private val console: Console, private val input: Input, private val nowMs: () -> Long) {
    suspend fun run(args: Args): Int {
        val action = args.positionals.firstOrNull() ?: "list"
        val rest = args.positionals.drop(1)
        // A flag on an action that doesn't take it would be ignored, and 'add alerts --rotate' would quietly make a sealed topic.
        FLAG_ACTIONS.forEach { (flag, actions) ->
            if (args.has(flag) && action !in actions) throw UsageException("--$flag goes with topics ${actions.first()}, not $action")
        }
        return when (action) {
            "list", "ls" -> {
                if (rest.isNotEmpty()) throw UsageException("topics list takes no names")
                list()
            }
            "key" -> key(nameArgument(rest, "key"), args.has("secret"))
            "add" -> add(nameArgument(rest, "add"), webhook = args.has("webhook"))
            "url" -> url(nameArgument(rest, "url"), rotate = args.has("rotate"))
            "rm", "remove" -> remove(nameArgument(rest, "rm"), args.has("yes"))
            "mute" -> setMuted(nameArgument(rest, "mute"), muted = true)
            "unmute" -> setMuted(nameArgument(rest, "unmute"), muted = false)
            else -> throw UsageException(
                "topics takes list, key <name>, add <name>, url <name>, rm <name>, mute <name> or unmute <name>, not '$action'",
            )
        }
    }

    private suspend fun list(): Int {
        val topics = vault.read().topics
        if (topics.isEmpty()) {
            console.err("No topics yet: add one with 'whsp topics add <name>'.")
            return ExitCode.OK
        }
        // A webhook topic's senders use its URL ('topics url'), never a publish key.
        val header = listOf("NAME", "KIND", "TOPIC ID", "PUBLISH KEY")
        val rows = topics.map { topic ->
            val name = printable(topic.name) + if (topic.muted) " (muted)" else ""
            listOf(name, topic.kind, topic.topicId, if (topic.isWebhook) "-" else topic.publicKey)
        }
        val widths = header.indices.map { column -> (rows + listOf(header)).maxOf { it[column].length } }
        (listOf(header) + rows).forEach { row ->
            console.out(row.mapIndexed { i, cell -> if (i == row.lastIndex) cell else cell.padEnd(widths[i]) }.joinToString("  "))
        }
        return ExitCode.OK
    }

    /**
     * One topic's key as an env file, for a machine that should only send to it (the publish key) or only read it (`--secret`): `pub`
     * and `sub` read these variables, so that machine needs no session, which would open every topic.
     */
    private suspend fun key(name: String, secret: Boolean): Int {
        val topic = vault.read().require(name)
        val label = printable(topic.name)
        if (topic.isWebhook && !secret) {
            throw CommandFailure("'$label' is a webhook topic: whatever sends to it posts to its URL ('whsp topics url ${shellQuoted(topic.name)}')")
        }
        console.out("# whsp topic $label (${topic.topicId})")
        console.out("$ENV_SERVER=$server")
        if (secret) {
            console.out("$ENV_SEC_KEY=${topic.privateKey}")
            console.err("whsp: this key reads every message on '$label': give it only to a machine that should read them.")
        } else {
            console.out("$ENV_PUB_KEY=${topic.publicKey}")
            console.err("Give this to whatever sends to '$label': it can publish to the topic but not read it.")
        }
        return ExitCode.OK
    }

    private suspend fun add(name: String, webhook: Boolean): Int {
        checkNameFree(vault.read().requireEditable(), name)
        // An older server would register a sealed topic and give no token: ask first, as the web and the app do.
        if (webhook && !vault.allowsWebhooks()) {
            throw CommandFailure(
                "this server doesn't make webhook topics (it's older than them): " +
                    "make a sealed one with 'whsp topics add ${shellQuoted(name)}'",
            )
        }
        val keys = WhspCrypto.generateTopicKeyPair()
        val sealed = VaultTopic(topicId = keys.topicId, name = name, publicKey = keys.publicKey, privateKey = keys.privateKey, createdAtMs = nowMs())
        val token = if (webhook) {
            addWebhook(sealed.copy(kind = TopicKind.WEBHOOK, webhookToken = WhspCrypto.newWebhookToken()))
        } else {
            addSealed(sealed)
            null
        }
        console.out("Added '$name' (topic ${sealed.topicId})")
        if (token != null) {
            console.out(vault.webhookUrl(token))
            console.err("Post JSON or text to that URL; whoever holds it can send to '$name'. 'whsp topics url ${shellQuoted(name)}' shows it again.")
        } else {
            console.err("For whatever sends to it: whsp topics key ${shellQuoted(name)} > $ENV_FILE_HINT")
        }
        return ExitCode.OK
    }

    /** Registers [topic], then saves it in the vault; a vault that won't take it takes its registration away too. */
    private suspend fun addSealed(topic: VaultTopic) {
        vault.registerTopic(topic.topicId)
        try {
            saveNew(topic)
        } catch (e: CancellationException) {
            throw e
        } catch (
            // Whatever kept the topic out of the vault (a name taken meanwhile, the server gone), its registration goes too, or it
            // would hold a place on the account no device can see.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            unregisterQuietly(topic.topicId)
            throw e
        }
    }

    /**
     * Saves [topic], with the token made here, in the vault, then registers it: the vault first, so the URL is never only on the
     * server. Its token, which is its URL. Refused for certain (a cap reached, a server that won't: [refusedForCertain]), it comes
     * out of the vault again. Any other failure (no answer, a `5xx`, a CLI too old) may have left it on the server, or says nothing
     * about it, so it stays in the vault, and 'topics url' (or the next load on another device) registers it from there.
     */
    private suspend fun addWebhook(topic: VaultTopic): String {
        saveNew(topic)
        return try {
            vault.syncWebhook(topic)
        } catch (e: ServerRefusal) {
            if (!refusedForCertain(e)) throw keptForLater(topic, e)
            removeQuietly(topic.topicId)
            unregisterQuietly(topic.topicId)
            throw e
        } catch (e: Unreachable) {
            throw keptForLater(topic, e)
        }
    }

    /**
     * A refusal that says the server won't take the topic: a `4xx` but these, which say nothing about it. `invalid_token` a new
     * sign-in may undo; a `vault_conflict` left after the retries means the vault kept changing; `update_required`, that this
     * CLI is too old. The same rule as the app's.
     */
    private fun refusedForCertain(e: ServerRefusal) = e.status in HTTP_CLIENT_ERRORS && e.code !in NOT_ABOUT_THE_TOPIC

    private fun keptForLater(topic: VaultTopic, cause: Exception): CommandFailure {
        val why = (cause as? ServerRefusal)?.let(::refusalMessage) ?: cause.message.orEmpty()
        val finish = "'whsp topics url ${shellQuoted(topic.name)}' finishes adding it"
        return CommandFailure("$why: '${printable(topic.name)}' is saved in your vault; $finish", cause)
    }

    private suspend fun saveNew(topic: VaultTopic) {
        vault.update { current ->
            checkNameFree(current, topic.name)
            VaultChange.Add(topic)
        }
    }

    /**
     * A webhook topic's URL, from the vault; with [rotate], a new one, made here and saved in the vault before the server is told,
     * which stops the old one at once. Either way the server is given the vault's token if it doesn't have it (a new one whose call
     * failed after it was saved). A sealed topic has none.
     */
    private suspend fun url(name: String, rotate: Boolean): Int {
        val snapshot = vault.read()
        val topic = snapshot.require(name)
        val label = printable(topic.name)
        if (!topic.isWebhook) {
            throw CommandFailure("'$label' is a sealed topic, with no URL: send with 'whsp pub ${shellQuoted(topic.name)}' or its publish key")
        }
        val token = if (rotate) {
            snapshot.requireEditable()
            val made = WhspCrypto.newWebhookToken()
            vault.update { current ->
                current.topics.firstOrNull { it.topicId == topic.topicId } ?: throw CommandFailure("'$label' was removed on another device")
                VaultChange.SetWebhookToken(topic.topicId, made)
            }
            val token = try {
                vault.syncWebhook(topic)
            } catch (e: CancellationException) {
                throw e
            } catch (
                // Any failure: the new URL is safe in the vault, and the next 'topics url' gives it to the server.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                console.err("whsp: the new URL for '$label' is saved in your vault; 'whsp topics url ${shellQuoted(topic.name)}' gives it to the server.")
                throw e
            }
            console.err("The old URL for '$label' no longer works: give this one to whatever sends to it.")
            token
        } else {
            vault.syncWebhook(topic)
        }
        console.out(vault.webhookUrl(token))
        return ExitCode.OK
    }

    private suspend fun remove(name: String, confirmed: Boolean): Int {
        val topic = vault.read().requireEditable().require(name)
        if (!confirmed) {
            console.err(
                "Remove '${printable(topic.name)}' (topic ${topic.topicId}) and its keys from your vault? " +
                    "Its messages can't be read without them. [y/N]",
            )
            val answer = input.readLine()?.trim()?.lowercase()
            if (answer != "y" && answer != "yes") throw CommandFailure("nothing removed")
        }
        val changed = vault.update { current ->
            VaultChange.Remove(topic.topicId).takeIf { current.topics.any { it.topicId == topic.topicId } }
        }
        // Even when another device removed it first: one that stopped before unregistering leaves this to do.
        vault.unregisterTopic(topic.topicId)
        console.out(if (changed == null) "'${printable(topic.name)}' was already removed" else "Removed '${printable(topic.name)}'")
        return ExitCode.OK
    }

    /**
     * Mutes or unmutes a topic: a muted one is left out of `whsp sub` with no topic, on every device. It is a preference kept in the
     * vault, so the server never learns it, and a topic named on the command line is still read.
     */
    private suspend fun setMuted(name: String, muted: Boolean): Int {
        val topic = vault.read().requireEditable().require(name)
        val label = printable(topic.name)
        val changed = vault.update { current ->
            val now = current.topics.firstOrNull { it.topicId == topic.topicId }
                ?: throw CommandFailure("'$label' was removed on another device")
            VaultChange.SetMuted(topic.topicId, muted).takeIf { now.muted != muted }
        }
        console.out(
            when {
                changed == null && muted -> "'$label' was already muted"
                changed == null -> "'$label' wasn't muted"
                muted -> "Muted '$label': 'whsp sub' with no topic leaves it out"
                else -> "Unmuted '$label'"
            },
        )
        return ExitCode.OK
    }

    private fun checkNameFree(current: VaultSnapshot, name: String) {
        if (TopicNames.problem(current.topics, name) == TopicNameProblem.TAKEN) {
            throw CommandFailure("there's already a topic called '${printable(name)}': pick another name")
        }
    }

    private suspend fun removeQuietly(topicId: String) {
        try {
            vault.update { current -> VaultChange.Remove(topicId).takeIf { current.topics.any { it.topicId == topicId } } }
        } catch (_: Unreachable) {
            // The failure that brought us here is what gets reported; a topic left in the vault gets its registration from 'topics url'.
        } catch (_: ServerRefusal) {
            // Likewise.
        } catch (_: CommandFailure) {
            // Likewise: the vault kept changing elsewhere.
        }
    }

    private suspend fun unregisterQuietly(topicId: String) {
        try {
            vault.unregisterTopic(topicId)
        } catch (_: Unreachable) {
            // The failure that brought us here is what gets reported; an orphan registration only counts against the account's cap.
        } catch (_: ServerRefusal) {
            // Likewise.
        }
    }

    private fun nameArgument(rest: List<String>, action: String): String {
        if (rest.size != 1) throw UsageException("topics $action takes one name; quote a name with spaces")
        val name = rest.single().trim()
        if (action == "add") checkName(name)
        return name
    }

    companion object {
        /** The statuses of a refusal that says the request was not taken. */
        private val HTTP_CLIENT_ERRORS = 400..499

        // ErrorCode.UPDATE_REQUIRED once forced updates are merged: the code is theirs.
        private const val UPDATE_REQUIRED = "update_required"

        /** The `4xx` codes that don't say the server refused a topic, see [refusedForCertain]. */
        private val NOT_ABOUT_THE_TOPIC = setOf(ErrorCode.INVALID_TOKEN, ErrorCode.VAULT_CONFLICT, UPDATE_REQUIRED)

        /** Each flag and the actions that take it, the first as help names it. */
        private val FLAG_ACTIONS = mapOf(
            "secret" to setOf("key"),
            "yes" to setOf("rm", "remove"),
            "webhook" to setOf("add"),
            "rotate" to setOf("url"),
        )
        val FLAGS = FLAG_ACTIONS.keys
        private const val ENV_FILE_HINT = "publisher.env"
        private const val MAX_NAME = 64
        private const val KEY_PREFIX = "whsp_"

        /** A name people type: not empty, at most [MAX_NAME] characters, no control characters, nothing that looks like a key. */
        fun checkName(name: String) {
            val problem = when {
                name.isEmpty() -> "a topic needs a name"
                name.length > MAX_NAME -> "a topic name takes at most $MAX_NAME characters"
                name.any { it.isISOControl() } -> "a topic name can't hold control characters"
                name.startsWith(KEY_PREFIX) -> "a topic name can't start with $KEY_PREFIX, which keys do"
                name.startsWith("-") -> "a topic name can't start with a dash"
                else -> null
            }
            if (problem != null) throw UsageException(problem)
        }
    }
}
