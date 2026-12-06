package dev.whsp.push

import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.PushKeyPair
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64

/*
 * The two keychain items the app and its Notification Service Extension share (docs/IOS.md §2.2), as their bytes read: JSON,
 * with keys in Base64URL.
 */

internal val keptJson = Json { ignoreUnknownKeys = true }

private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

/**
 * What the extension reads of the signed-in session the app keeps (mobile/shared's `SessionRecord`, whose JSON this reads): the
 * token, for the fetch a push without its message needs, and `vault_data_key` with the vault as the app last fetched it, for the
 * topics' names and keys. Never the password, which nothing keeps.
 */
@Serializable
internal class KeptSession(val token: String, @SerialName("vault_data_key") val vaultDataKey: String, val vault: EncryptedVaultRecord)

/** This install's push keys as their keychain item holds them (docs/PROTOCOL.md §4, Devices): made once, by the app. */
@Serializable
internal class KeptPushKeys(val p256dh: String, val auth: String, @SerialName("private_key") val privateKey: String) {
    constructor(keys: PushKeyPair) : this(base64Url.encode(keys.publicKey), base64Url.encode(keys.authSecret), base64Url.encode(keys.privateKey))

    fun open(): PushKeyPair = PushKeyPair(base64Url.decode(p256dh), base64Url.decode(privateKey), base64Url.decode(auth))
}

/** [keys] as the bytes their keychain item holds. */
fun encodePushKeys(keys: PushKeyPair): ByteArray = keptJson.encodeToString(KeptPushKeys.serializer(), KeptPushKeys(keys)).encodeToByteArray()

/** The push keys in [kept], their keychain item's bytes. Throws when they aren't that. */
fun decodePushKeys(kept: ByteArray): PushKeyPair = keptJson.decodeFromString(KeptPushKeys.serializer(), kept.decodeToString()).open()
