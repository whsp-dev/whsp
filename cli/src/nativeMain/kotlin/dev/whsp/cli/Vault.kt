package dev.whsp.cli

import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspAccountCrypto
import kotlin.coroutines.cancellation.CancellationException

/** A decrypted vault and the revision it was read at. */
class VaultSnapshot(val revision: Long, val vault: TopicVault) {
    val topics: List<VaultTopic> get() = vault.topics
}

/** The signed-in account's Topic Vault. It is opened here with the session's `vault_data_key`; the server only ever holds it encrypted. */
class Vault(private val account: AccountClient, private val session: Session) {
    suspend fun read(): VaultSnapshot = open(account.vault(session.token))

    private suspend fun open(record: EncryptedVaultRecord): VaultSnapshot {
        val vault = try {
            WhspAccountCrypto.decryptVault(session.vaultKey(), record.encryptedVault)
        } catch (e: CancellationException) {
            throw e
        } catch (
            // A vault this key can't open (a key from an old sign-in, a vault re-keyed elsewhere, a newer format) is one failure to
            // the person running the CLI, whatever the crypto provider or the JSON decoder threw.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            throw CommandFailure("your vault doesn't open with this device's key (${e::class.simpleName}): run 'whsp logout', then 'whsp login'")
        }
        return VaultSnapshot(record.revision, vault)
    }
}

private const val REPLACEMENT = '�'

/** [text] with control characters replaced, so a name from the vault or the command line can't send escapes to the terminal. */
internal fun printable(text: String): String = text.map { if (it == '\t' || !it.isISOControl()) it else REPLACEMENT }.joinToString("")
