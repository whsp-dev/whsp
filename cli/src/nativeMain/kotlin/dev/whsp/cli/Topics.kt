package dev.whsp.cli

import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspCrypto

/**
 * `whsp topics`: lists, adds and removes the topics in the signed-in account's vault. Secret keys are shown only with `--keys`. A
 * change is written with `expected_revision`, so one made on another device at the same time is kept, not overwritten ([Vault]).
 */
class Topics(private val vault: Vault, private val console: Console, private val input: Input, private val nowMs: () -> Long) {
    suspend fun run(args: Args): Int {
        val action = args.positionals.firstOrNull() ?: "list"
        val rest = args.positionals.drop(1)
        return when (action) {
            "list", "ls" -> {
                if (rest.isNotEmpty()) throw UsageException("topics list takes no names")
                list(args.has("keys"))
            }
            "add" -> add(nameArgument(rest, "add"))
            "rm", "remove" -> remove(nameArgument(rest, "rm"), args.has("yes"))
            else -> throw UsageException("topics takes list, add <name> or rm <name>, not '$action'")
        }
    }

    private suspend fun list(withKeys: Boolean): Int {
        val topics = vault.read().topics
        if (topics.isEmpty()) {
            console.err("No topics yet: add one with 'whsp topics add <name>'.")
            return ExitCode.OK
        }
        if (withKeys) console.err("whsp: secret keys read every message on their topic: keep this output out of logs, chats and screen shares.")
        val header = listOfNotNull("NAME", "TOPIC ID", "PUBLISH KEY", "SECRET KEY".takeIf { withKeys })
        val rows = topics.map { topic ->
            listOfNotNull(
                printable(topic.name) + if (topic.muted) " (muted)" else "",
                topic.topicId,
                topic.publicKey,
                topic.privateKey.takeIf { withKeys },
            )
        }
        val widths = header.indices.map { column -> (rows + listOf(header)).maxOf { it[column].length } }
        (listOf(header) + rows).forEach { row ->
            console.out(row.mapIndexed { i, cell -> if (i == row.lastIndex) cell else cell.padEnd(widths[i]) }.joinToString("  "))
        }
        return ExitCode.OK
    }

    private suspend fun add(name: String): Int {
        val keys = WhspCrypto.generateTopicKeyPair()
        val topic = VaultTopic(topicId = keys.topicId, name = name, publicKey = keys.publicKey, privateKey = keys.privateKey, createdAtMs = nowMs())
        vault.update { current ->
            if (current.topics.any { it.name.equals(name, ignoreCase = true) }) {
                throw CommandFailure("there's already a topic called '${printable(name)}': pick another name")
            }
            current.copy(topics = current.topics + topic)
        }
        console.out("Added '$name' (topic ${topic.topicId}). Its publish key, for whatever sends to it:")
        console.out(topic.publicKey)
        return ExitCode.OK
    }

    private suspend fun remove(name: String, confirmed: Boolean): Int {
        val topic = vault.read().require(name)
        if (!confirmed) {
            console.err(
                "Remove '${printable(topic.name)}' (topic ${topic.topicId}) and its keys from your vault? " +
                    "Its messages can't be read without them. [y/N]",
            )
            val answer = input.readLine()?.trim()?.lowercase()
            if (answer != "y" && answer != "yes") throw CommandFailure("nothing removed")
        }
        val changed = vault.update { current ->
            current.copy(topics = current.topics.filter { it.topicId != topic.topicId }).takeIf { it.topics.size != current.topics.size }
        }
        console.out(if (changed == null) "'${printable(topic.name)}' was already removed" else "Removed '${printable(topic.name)}'")
        return ExitCode.OK
    }

    private fun nameArgument(rest: List<String>, action: String): String {
        if (rest.size != 1) throw UsageException("topics $action takes one name; quote a name with spaces")
        val name = rest.single().trim()
        if (action == "add") checkName(name)
        return name
    }

    companion object {
        val FLAGS = setOf("keys", "yes")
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
