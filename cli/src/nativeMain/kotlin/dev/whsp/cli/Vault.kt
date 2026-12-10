package dev.whsp.cli

import dev.whsp.client.AccountClient
import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.VAULT_EDIT_TRIES
import dev.whsp.client.VaultChange
import dev.whsp.client.VaultKeptChanging
import dev.whsp.client.VaultSnapshot
import dev.whsp.client.editVault
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import kotlin.coroutines.cancellation.CancellationException

/** The topic called [name] (exactly, else ignoring case), or with that topic id. */
fun VaultSnapshot.find(name: String): VaultTopic? {
    val wanted = name.trim()
    return topics.firstOrNull { it.name == wanted }
        ?: topics.filter { it.name.equals(wanted, ignoreCase = true) }.singleOrNull()
        ?: topics.firstOrNull { it.topicId == wanted }
}

fun VaultSnapshot.require(name: String): VaultTopic = find(name)
    ?: throw CommandFailure("there's no topic called '${printable(name)}' in your vault: 'whsp topics' lists them")

/**
 * The vault on [server] was saved by a newer whsp (its [version] is past this one's): this one neither uses nor writes it, so nothing
 * that newer client keeps in it can be damaged, and asks to be updated (docs/PROTOCOL.md §4).
 */
class VaultTooNew(val server: String, val version: Int) :
    Exception("the vault on $server is version $version, newer than this whsp's ${WhspProtocol.VAULT_VERSION}")

/**
 * The signed-in account's Topic Vault. It is opened here with the session's `vault_data_key`; the server only ever holds it
 * encrypted. [update] writes with `expected_revision` and, when another device wrote first (`409 vault_conflict`), reads the vault
 * again and reapplies the change, up to [MAX_TRIES] times.
 */
class Vault(private val account: AccountClient, private val session: Session, private val nowMs: () -> Long) {
    suspend fun read(): VaultSnapshot = open(account.vault(session.token))

    /** The account's topics the server has paused: past its plan's topic cap, counted from the oldest (docs/PROTOCOL.md §6, Plans). */
    suspend fun pausedTopicIds(): Set<String> = account.topics(session.token).filter { it.disabled }.map { it.topicId }.toSet()

    /** Registers a new topic id to the account: the relay carries only registered topics (docs/PROTOCOL.md §4). */
    suspend fun registerTopic(topicId: String) = account.registerTopic(session.token, topicId)

    /**
     * Gives the server the token webhook topic [topic] has in the newest vault, registering the topic when the server doesn't hold
     * it: a token is saved in the vault before the server is told, so one whose call failed is sent again here. Sends nothing when
     * the server has it already. The token. When the vault changes meanwhile (`409 vault_conflict`), it's read again, up to
     * [MAX_TRIES] times.
     */
    suspend fun syncWebhook(topic: VaultTopic): String {
        repeat(MAX_TRIES) {
            val snapshot = read()
            val (now, token) = webhookIn(snapshot, topic)
            try {
                val held = account.topics(session.token).firstOrNull { it.topicId == now.topicId }
                when {
                    held == null -> account.registerWebhookTopic(session.token, now.topicId, now.publicKey, token, snapshot.revision)
                    held.webhookTokenHash != WhspCrypto.webhookTokenHash(token) ->
                        account.setWebhookToken(session.token, now.topicId, token, snapshot.revision)
                }
                return token
            } catch (e: ServerRefusal) {
                if (e.code != ErrorCode.VAULT_CONFLICT) throw e
            }
        }
        throw CommandFailure("${VaultKeptChanging(MAX_TRIES).message}: try again")
    }

    /** Webhook topic [topic] as [snapshot] has it, with its token. */
    private fun webhookIn(snapshot: VaultSnapshot, topic: VaultTopic): Pair<VaultTopic, String> {
        val label = printable(topic.name)
        val now = snapshot.topics.firstOrNull { it.topicId == topic.topicId } ?: throw CommandFailure("'$label' was removed on another device")
        val token = now.webhookToken
            ?: throw CommandFailure("your vault has no URL for '$label': make one with 'whsp topics url ${shellQuoted(now.name)} --rotate'")
        return now to token
    }

    /** A webhook topic's URL on the signed-in server. */
    fun webhookUrl(webhookToken: String): String = account.webhookUrl(webhookToken)

    /** Unregisters a topic, deleting its stored messages; false when the account didn't hold it. */
    suspend fun unregisterTopic(topicId: String): Boolean = account.unregisterTopic(session.token, topicId)

    /**
     * Makes the change [change] returns for the latest vault and writes it; [change] may run more than once, and returns null when
     * there's nothing to change. The change made, or null. A vault a newer whsp wrote is never even read ([VaultTooNew]).
     */
    suspend fun update(change: (VaultSnapshot) -> VaultChange?): VaultChange? = try {
        editVault(
            read = { read() },
            write = { current, changed ->
                val encrypted = WhspAccountCrypto.encryptVaultJson(session.vaultKey(), changed)
                account.putVault(session.token, PutVaultRequest(expectedRevision = current.revision, encryptedVault = encrypted))
            },
            nowMs = nowMs,
            tries = MAX_TRIES,
            change = change,
        )
    } catch (e: VaultKeptChanging) {
        throw CommandFailure("${e.message}: try again", e)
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
        // It opened, so the key is right: one a newer whsp saved means updating this one.
        val version = WhspAccountCrypto.vaultVersion(json)
        if (version > WhspProtocol.VAULT_VERSION) throw VaultTooNew(session.serverUrl.http, version)
        return try {
            VaultSnapshot(record.revision, json)
        } catch (e: IllegalArgumentException) {
            throw CommandFailure("your vault opened but isn't one this whsp can read (${e::class.simpleName})")
        }
    }

    companion object {
        const val MAX_TRIES = VAULT_EDIT_TRIES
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
