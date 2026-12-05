package dev.whsp.cli

import dev.whsp.client.AccountClient
import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspProtocol
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.coroutines.cancellation.CancellationException

/**
 * A decrypted vault at the revision it was read at: the JSON it holds, every field kept, and the [vault] the CLI reads from it.
 * Changes are made to [json] ([VaultChange]), so a field a newer client added survives the CLI writing the vault.
 */
class VaultSnapshot(val revision: Long, val json: JsonObject) {
    constructor(revision: Long, vault: TopicVault) : this(revision, cliJson.encodeToJsonElement(vault).jsonObject)

    val vault: TopicVault = cliJson.decodeFromJsonElement(json)
    val topics: List<VaultTopic> get() = vault.topics

    /** The topic called [name] (exactly, else ignoring case), or with that topic id. */
    fun find(name: String): VaultTopic? {
        val wanted = name.trim()
        return topics.firstOrNull { it.name == wanted }
            ?: topics.filter { it.name.equals(wanted, ignoreCase = true) }.singleOrNull()
            ?: topics.firstOrNull { it.topicId == wanted }
    }

    fun require(name: String): VaultTopic = find(name)
        ?: throw CommandFailure("there's no topic called '${printable(name)}' in your vault: 'whsp topics' lists them")

    /**
     * This snapshot, when the CLI may change it. A vault a newer whsp wrote is read (its topics listed, used by name, their keys
     * shown) but never written, so nothing that newer client keeps in it can be damaged (docs/PROTOCOL.md §4).
     */
    fun requireEditable(): VaultSnapshot {
        if (!vault.isEditable) throw CommandFailure("${newerVault(vault.version)}, so this one only reads it: update whsp to change your topics")
        return this
    }
}

/** How the CLI names a vault of [version], which a newer whsp wrote. */
internal fun newerVault(version: Int) = "your vault was saved by a newer whsp (vault version $version; this one knows ${WhspProtocol.VAULT_VERSION})"

/** One change the CLI makes to a vault, applied to its JSON so everything else in it stays as it was. */
sealed interface VaultChange {
    class Add(val topic: VaultTopic) : VaultChange

    class Remove(val topicId: String) : VaultChange

    class SetMuted(val topicId: String, val muted: Boolean) : VaultChange

    /** [vault] with this change made and `updated_at_ms` set to [nowMs]. */
    fun applyTo(vault: JsonObject, nowMs: Long): JsonObject {
        val topics = (vault["topics"] as? JsonArray).orEmpty()
        val changed = when (this) {
            is Add -> topics + cliJson.encodeToJsonElement(topic)
            is Remove -> topics.filter { topicIdOf(it) != topicId }
            // The topic's other fields, known or not, stay as they were.
            is SetMuted -> topics.map { if (it is JsonObject && topicIdOf(it) == topicId) JsonObject(it + ("muted" to JsonPrimitive(muted))) else it }
        }
        return JsonObject(vault + mapOf("topics" to JsonArray(changed), "updated_at_ms" to JsonPrimitive(nowMs)))
    }

    private fun topicIdOf(topic: JsonElement): String? = (topic as? JsonObject)?.get("topic_id")?.jsonPrimitive?.contentOrNull
}

/**
 * The signed-in account's Topic Vault. It is opened here with the session's `vault_data_key`; the server only ever holds it
 * encrypted. [update] writes with `expected_revision` and, when another device wrote first (`409 vault_conflict`), reads the vault
 * again and reapplies the change, up to [MAX_TRIES] times.
 */
class Vault(private val account: AccountClient, private val session: Session, private val nowMs: () -> Long) {
    suspend fun read(): VaultSnapshot = open(account.vault(session.token))

    /** Registers a new topic id to the account: the relay carries only registered topics (docs/PROTOCOL.md §4). */
    suspend fun registerTopic(topicId: String) = account.registerTopic(session.token, topicId)

    /** Unregisters a topic, deleting its stored messages; false when the account didn't hold it. */
    suspend fun unregisterTopic(topicId: String): Boolean = account.unregisterTopic(session.token, topicId)

    /**
     * Makes the change [change] returns for the latest vault and writes it; [change] may run more than once, and returns null when
     * there's nothing to change. The change made, or null. A vault a newer whsp wrote is never written ([VaultSnapshot.requireEditable]).
     */
    suspend fun update(change: (VaultSnapshot) -> VaultChange?): VaultChange? {
        repeat(MAX_TRIES) {
            val current = read().requireEditable()
            val wanted = change(current) ?: return null
            val encrypted = WhspAccountCrypto.encryptVaultJson(session.vaultKey(), wanted.applyTo(current.json, nowMs()))
            try {
                account.putVault(session.token, PutVaultRequest(expectedRevision = current.revision, encryptedVault = encrypted))
                return wanted
            } catch (e: ServerRefusal) {
                if (e.code != ErrorCode.VAULT_CONFLICT) throw e
            }
        }
        throw CommandFailure("the vault kept changing on another device while this was saved ($MAX_TRIES tries): try again")
    }

    private suspend fun open(record: EncryptedVaultRecord): VaultSnapshot {
        val json = try {
            WhspAccountCrypto.decryptVaultJson(session.vaultKey(), record.encryptedVault)
        } catch (e: CancellationException) {
            throw e
        } catch (
            // A vault this key can't open (a key from an old sign-in, a vault re-keyed elsewhere) is one failure to the person running
            // the CLI, whatever the crypto provider or the JSON parser threw.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            throw CommandFailure("your vault doesn't open with this device's key (${e::class.simpleName}): run 'whsp login --force' to sign in again")
        }
        return try {
            VaultSnapshot(record.revision, json)
        } catch (e: IllegalArgumentException) {
            // It opened, so the key is right: a newer whsp may have changed what this one reads.
            val version = WhspAccountCrypto.vaultVersion(json)
            if (version > WhspProtocol.VAULT_VERSION) throw CommandFailure("${newerVault(version)} that this one can't read: update whsp")
            throw CommandFailure("your vault opened but isn't one this whsp can read (${e::class.simpleName})")
        }
    }

    companion object {
        const val MAX_TRIES = 5
    }
}

private const val REPLACEMENT = '�'

/** [text] with control characters replaced, so a name from the vault or the command line can't send escapes to the terminal. */
internal fun printable(text: String): String = text.map { if (it == '\t' || !it.isISOControl()) it else REPLACEMENT }.joinToString("")

/** Where `pub` and `sub` find the topics they're given by name: the vault of the account signed in on this device. */
interface TopicSource {
    /** The session, read from this device; a [UsageException] that starts with [keyHint] when no one is signed in. */
    fun session(keyHint: String): Session

    suspend fun read(session: Session): VaultSnapshot
}

/** No one signed in: only raw keys work. */
object NoTopics : TopicSource {
    override fun session(keyHint: String): Session = throw notSignedIn(keyHint)

    override suspend fun read(session: Session): VaultSnapshot = throw CommandFailure("not signed in: run 'whsp login'")
}

internal fun notSignedIn(keyHint: String) = UsageException("$keyHint; or run 'whsp login' to use your topics by name")

/** Topics by name go to the server the session is on; `--server` belongs with a raw key. */
internal fun checkNoServer(args: Args, session: Session) {
    if (args.single("server") != null) {
        throw UsageException("--server goes with a key: topics by name are on the server you signed in to, ${session.server}")
    }
}
