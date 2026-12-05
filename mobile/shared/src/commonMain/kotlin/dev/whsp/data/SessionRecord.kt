package dev.whsp.data

import dev.whsp.core.EncryptedVaultRecord
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The signed-in session as the [SecretStore] keeps it, sealed under a keystore key (docs/MOBILE.md, decision 4): the token and
 * `vault_data_key` (base64url), so the app opens without the password, and the vault as the server last sent it, still encrypted,
 * so the topics show before the network answers.
 */
@Serializable
internal data class SessionRecord(
    @SerialName("account_id") val accountId: String,
    val email: String,
    val token: String,
    @SerialName("vault_data_key") val vaultDataKey: String,
    val vault: EncryptedVaultRecord,
)
