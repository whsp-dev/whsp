package dev.whsp.core

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Keypair and deterministic topic identifier for a single whsp channel. */
@Serializable
data class TopicKeyPair(val topicId: String, val publicKey: String, val privateKey: String)

/** Interactive action button attached to a decrypted notification payload (up to 3 recommended). */
@Serializable
data class NotificationAction(val label: String, val url: String)

/**
 * Decrypted push notification payload (only ever readable by endpoints holding the secret key). [via] says how it came: `webhook`
 * ([VIA_WEBHOOK]) when the server sealed it on arrival at a webhook topic's URL, absent when the sender sealed it (docs/PROTOCOL.md §2).
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class NotificationPayload(
    val title: String? = null,
    val body: String,
    val priority: Int = 3,
    val tags: List<String> = emptyList(),
    @SerialName("click_url") val clickUrl: String? = null,
    val actions: List<NotificationAction> = emptyList(),
    @SerialName("sent_at_ms") val sentAtMs: Long? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val via: String? = null,
) {
    companion object {
        const val VIA_WEBHOOK = "webhook"
    }
}

/** Opaque ciphertext envelope sent by publishers to the blind relay. */
@Serializable
data class PublishEnvelope(
    val version: Int = WhspProtocol.VERSION,
    val ciphertext: String,
    @Serializable(with = TtlSecondsSerializer::class) @SerialName("ttl_seconds") val ttlSeconds: Int = WhspProtocol.DEFAULT_TTL_SECONDS,
    val priority: Int = 3,
)

/**
 * A text frame the relay sends on a WebSocket (docs/PROTOCOL.md §3, Live events), told apart by its `type`: `message` (a
 * [RelayMessage], its fields beside `type`), `removed`, `topic_removed`, `synced`, `error` and `pong`; also a change in a [SyncPage].
 * Encode and decode one with [LiveEvent.serializer], never a subclass's own serializer, which leaves `type` out. A client skips a
 * `type` it doesn't know.
 *
 * [seq] is the change's number among its account's changes (§3, Sync), sent only to that account (by sync, history pages and an
 * account connection that follows the account): a topic's own routes leave it out, so a topic id tells nothing about the account's
 * other topics.
 */
@Serializable
sealed interface LiveEvent

/**
 * Opaque message stored and broadcast by the blind relay server; on a WebSocket it is the `message` [LiveEvent]. [expiresAtMs] is
 * when its `ttl_seconds` runs out, by the server's clock: a client hides it from then on, offline too (§3, Live events). Null only
 * from a server older than the field, whose messages go when it says so.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialName("message")
@Serializable
data class RelayMessage(
    val id: String,
    @SerialName("topic_id") val topicId: String,
    val version: Int = WhspProtocol.VERSION,
    val ciphertext: String,
    @SerialName("created_at_ms") val createdAtMs: Long,
    val priority: Int = 3,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val seq: Long? = null,
    @SerialName("expires_at_ms") @EncodeDefault(EncodeDefault.Mode.NEVER) val expiresAtMs: Long? = null,
) : LiveEvent

/**
 * What `POST /v1/hook/{token}` answers: the stored message's [id] and when it runs out by the server's clock, [expiresAtMs] (a
 * `ttl_seconds` over the server's longest shows here shortened). Nothing else of the stored message: a sender has no use for it.
 */
@Serializable
data class WebhookReceipt(val id: String, @SerialName("expires_at_ms") val expiresAtMs: Long)

/** The relay no longer holds message [id] (it expired, was deleted or was pushed out by the topic's cap): drop it wherever it's shown. */
@OptIn(ExperimentalSerializationApi::class)
@SerialName("removed")
@Serializable
data class RemovedEvent(val id: String, @SerialName("topic_id") val topicId: String, @EncodeDefault(EncodeDefault.Mode.NEVER) val seq: Long? = null) :
    LiveEvent

/** (Account sync only) [topicId] left the account: every message of it is gone, so drop them all. */
@SerialName("topic_removed")
@Serializable
data class TopicRemovedEvent(@SerialName("topic_id") val topicId: String, val seq: Long) : LiveEvent

/**
 * The replay is over and what follows is live: for one topic ([topicId]) when the connection follows a list of topics, or for the
 * whole account, up to change [seq], when it follows the account.
 */
@OptIn(ExperimentalSerializationApi::class)
@SerialName("synced")
@Serializable
data class SyncedEvent(
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("topic_id") val topicId: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val seq: Long? = null,
) : LiveEvent

/** The relay refused or ended one topic of an account connection: [error] is a code from the Errors table, as on HTTP. */
@SerialName("error")
@Serializable
data class TopicErrorEvent(@SerialName("topic_id") val topicId: String, val error: String, val message: String) : LiveEvent

/**
 * The relay's answer to a [LivePingFrame], sent after whatever it already had waiting for the connection: proof the connection works
 * both ways, which a browser can't get from WebSocket pings.
 */
@SerialName("pong")
@Serializable
data object PongEvent : LiveEvent

/**
 * The frame a client sends on the account connection (`WS /v1/account/ws`). Without [since] it follows [topicIds], which the account
 * of [token] must hold: each one is replayed (`message` frames, then `synced`) and then streamed live; sending a topic again replays
 * it again. With [since] (a cursor from §3, Sync) it follows the whole account instead, topics added later included: the changes
 * after [since] are replayed, then `synced`, then each change live, every one carrying its `seq`. [client] is the `Whsp-Client`
 * value for a client that can't set headers on a WebSocket's handshake (the web); a header on the handshake wins.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class LiveSubscribeFrame(
    val type: String = TYPE,
    val token: String,
    @SerialName("topic_ids") val topicIds: List<String> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val since: Long? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val client: String? = null,
) {
    companion object {
        const val TYPE = "subscribe"
    }
}

/**
 * The client's heartbeat on the account connection, which the relay answers with [PongEvent]. The web app sends one every `30 s` and
 * reconnects when nothing comes back within `10 s` (docs/PROTOCOL.md §3); a client may never send one.
 */
@Serializable
data class LivePingFrame(val type: String = TYPE) {
    companion object {
        const val TYPE = "ping"
    }
}

/**
 * One page of an account's delta (`GET /v1/account/sync`): its [changes] after the cursor it was asked for, oldest first (`message`,
 * `removed` and `topic_removed` events, each with its `seq`), and the [cursor] to ask from next. While [more] is true there are
 * further changes, and the next page is asked for from [cursor] straight away.
 */
@Serializable
data class SyncPage(val changes: List<LiveEvent>, val cursor: Long, val more: Boolean)

/**
 * One page of an account's stored messages, newest first (`GET /v1/account/messages`), each with its `seq`; [more] says whether
 * older ones are left, asked for with `before` set to the last one's `seq`. [cursor] is the account's newest change when the page
 * was read, so a client that starts from this page takes deltas from it and misses nothing.
 */
@Serializable
data class MessagePage(val messages: List<RelayMessage>, val cursor: Long, val more: Boolean)

/**
 * Single topic entry inside a user's client-encrypted Topic Vault. [kind] is how it receives messages, fixed when it was made:
 * [TopicKind.SEALED] (absent in the JSON) or [TopicKind.WEBHOOK], whose current token is [webhookToken] (absent on a sealed topic),
 * so every device can show its URL (docs/PROTOCOL.md §4).
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VaultTopic(
    @SerialName("topic_id") val topicId: String,
    val name: String,
    val icon: String = "terminal",
    @SerialName("public_key") val publicKey: String,
    @SerialName("private_key") val privateKey: String,
    @SerialName("created_at_ms") val createdAtMs: Long,
    val muted: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val kind: String = TopicKind.SEALED,
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("webhook_token") val webhookToken: String? = null,
) {
    val isWebhook: Boolean get() = kind == TopicKind.WEBHOOK
}

/** How a topic receives messages, chosen when it's made and fixed for its life (docs/PROTOCOL.md §1). */
object TopicKind {
    /** Senders seal each message with the publish key; the server only ever holds ciphertext. */
    const val SEALED = "sealed"

    /** Anything posts to the topic's webhook URL, and the server seals each message with the topic's public key as it arrives. */
    const val WEBHOOK = "webhook"
}

/**
 * The body of `PUT /v1/account/topics/{topicId}`: none, or `{"kind":"sealed"}`, registers a sealed topic. A webhook topic sends
 * `{"kind":"webhook","public_key":"whsp_pub_...","webhook_token":"whsp_hook_...","vault_revision":n}`: the key whose topic id is
 * `{topicId}`, which the server seals with; the token the client made and saved in the vault; and the revision of the vault it
 * read the token from, so a device holding an older vault can't put back what another replaced (docs/PROTOCOL.md §4).
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TopicRegistration(
    val kind: String = TopicKind.SEALED,
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("public_key") val publicKey: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("webhook_token") val webhookToken: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("vault_revision") val vaultRevision: Long? = null,
)

/**
 * The body of `POST /v1/account/topics/{topicId}/webhook-token`: the webhook topic's token now, which the client made and saved in
 * the vault first, and the revision of the vault it read it from. Its URL is `<server>/v1/hook/<token>`.
 */
@Serializable
data class WebhookTokenUpdate(@SerialName("webhook_token") val webhookToken: String, @SerialName("vault_revision") val vaultRevision: Long)

/** `GET /v1/account/topics`: every topic the account registered. */
@Serializable
data class AccountTopicsResponse(val topics: List<AccountTopic>)

/**
 * A topic as the server holds it: its kind and, for a webhook topic, [webhookTokenHash], [WhspCrypto.webhookTokenHash] of its token,
 * which a client compares with its vault's.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class AccountTopic(
    @SerialName("topic_id") val topicId: String,
    val kind: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("webhook_token_hash") val webhookTokenHash: String? = null,
    /** Paused: past the account's plan's topic cap, counted from its oldest topic. Sending to it is `403 topic_disabled`. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val disabled: Boolean = false,
)

/**
 * Decrypted Topic Vault synced opaquely as AES-256-GCM ciphertext through `whsp-server`. A vault whose [version] is newer than
 * [WhspProtocol.VAULT_VERSION] was written by a newer client: this one reads what it understands and never writes it
 * (docs/PROTOCOL.md §4).
 */
@Serializable
data class TopicVault(
    val version: Int = WhspProtocol.VAULT_VERSION,
    @SerialName("updated_at_ms") val updatedAtMs: Long,
    val topics: List<VaultTopic> = emptyList(),
) {
    /** Whether this client may change and save the vault: only one whose version it knows. */
    val isEditable: Boolean get() = version <= WhspProtocol.VAULT_VERSION
}

/** A vault of [version], newer than this client knows, that it was asked to write: it reads such a vault, never writes it. */
class NewerVaultException(val version: Int) :
    IllegalStateException("The vault is version $version, newer than this client's ${WhspProtocol.VAULT_VERSION}: it is read, never written")

/** Server-stored opaque vault record alongside key-wrapping blobs and optimistic revision. */
@Serializable
data class EncryptedVaultRecord(
    val revision: Long,
    @SerialName("encrypted_vault") val encryptedVault: String,
    @SerialName("password_wrapped_key") val passwordWrappedKey: String,
    @SerialName("recovery_wrapped_key") val recoveryWrappedKey: String,
    @SerialName("updated_at_ms") val updatedAtMs: Long,
)

/**
 * Public deployment configuration returned by `GET /v1/config`, with the caps every account here has (docs/PROTOCOL.md §3): topics
 * registered, devices getting push (null: no cap), messages stored across its topics in a UTC day (null: no cap), and the
 * longest a message is kept. A client shows them and offers lifetimes up to [maxTtlSeconds]; the server enforces them whatever a client offers.
 * [minVersions] is the oldest version of each platform's client the server takes; a server from before minimums leaves it out.
 */
@Serializable
data class ServerPublicConfig(
    val version: Int = WhspProtocol.VERSION,
    @SerialName("allow_signup") val allowSignup: Boolean = true,
    @SerialName("turnstile_site_key") val turnstileSiteKey: String? = null,
    @SerialName("web_push_key") val webPushKey: String? = null,
    @SerialName("max_topic_count") val maxTopicCount: Int = WhspProtocol.MAX_TOPICS_PER_ACCOUNT,
    @SerialName("max_device_count") val maxDeviceCount: Int? = null,
    @SerialName("max_daily_message_count") val maxDailyMessageCount: Int? = null,
    @SerialName("max_ttl_seconds") val maxTtlSeconds: Int = WhspProtocol.MAX_TTL_SECONDS,
    @SerialName("min_versions") val minVersions: MinVersions = MinVersions(),
    /** Where to buy Pro by the month and by the year (docs/PROTOCOL.md §6, Plans); null on a server that sells nothing. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("upgrade_monthly_url") val upgradeMonthlyUrl: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("upgrade_yearly_url") val upgradeYearlyUrl: String? = null,
)

/**
 * The oldest version of each platform's client a server takes (`/v1/config`'s `min_versions`), null where it has none. An app
 * compares its own with [forPlatform] at launch, before anyone signs in, and shows Update whsp when it's older.
 */
@Serializable
data class MinVersions(val android: String? = null, val ios: String? = null, val cli: String? = null, val bridge: String? = null) {
    /** The minimum for [platform] (a [ClientPlatform]), or null: none, or a platform with no minimum (the web). */
    fun forPlatform(platform: String): String? = when (platform) {
        ClientPlatform.ANDROID -> android
        ClientPlatform.IOS -> ios
        ClientPlatform.CLI -> cli
        ClientPlatform.BRIDGE -> bridge
        else -> null
    }
}

@Serializable
data class SignupRequest(
    val email: String,
    @SerialName("auth_key") val authKey: String,
    @SerialName("recovery_auth_key") val recoveryAuthKey: String,
    @SerialName("encrypted_vault") val encryptedVault: String,
    @SerialName("password_wrapped_key") val passwordWrappedKey: String,
    @SerialName("recovery_wrapped_key") val recoveryWrappedKey: String,
    @SerialName("turnstile_token") val turnstileToken: String? = null,
)

@Serializable
data class LoginRequest(val email: String, @SerialName("auth_key") val authKey: String)

/** `DELETE /v1/account`: the password's `auth_key` again, so a token alone (a browser left signed in) can't delete the account. */
@Serializable
data class DeleteAccountRequest(@SerialName("auth_key") val authKey: String)

/**
 * `PUT /v1/account/devices/{deviceId}`: a phone or a browser that wants wake-ups. [platform] is `android` ([PLATFORM_ANDROID]),
 * `ios` ([PLATFORM_IOS]) or `web` ([PLATFORM_WEB]); [pushToken] is the push service's token (FCM's installation id, or the APNs
 * device token as hex), or a browser's push subscription endpoint, with its [webPushKeys]. An iPhone sends [pushKeys], the keys
 * its pushes are encrypted for, and [apnsEnvironment], which of Apple's two services its token belongs to. [sealedName] is what the
 * person calls it, sealed with [WhspAccountCrypto.sealDeviceName] so only the account's devices read it, and [mutedTopicIds] the
 * topics it gets no wake-up for. The account is the session's, never the body's.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class DeviceRegistration(
    val platform: String,
    @SerialName("push_token") val pushToken: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("sealed_name") val sealedName: String? = null,
    @SerialName("muted_topic_ids") val mutedTopicIds: List<String> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("web_push_keys") val webPushKeys: WebPushKeys? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("push_keys") val pushKeys: WebPushKeys? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("apns_environment") val apnsEnvironment: String? = null,
) {
    companion object {
        const val PLATFORM_ANDROID = "android"
        const val PLATFORM_IOS = "ios"
        const val PLATFORM_WEB = "web"

        /** [apnsEnvironment] of an App Store or TestFlight build. */
        const val APNS_PRODUCTION = "production"

        /** [apnsEnvironment] of a build signed for development, whose token only Apple's sandbox takes. */
        const val APNS_DEVELOPMENT = "development"
    }
}

/**
 * The keys a push is encrypted for (RFC 8291): a P-256 public key (65 bytes, uncompressed) and a 16-byte secret, Base64URL. A
 * browser's are its push subscription's, as `PushSubscription.toJSON()` gives them; an iPhone makes its own and keeps the private
 * half in its keychain.
 */
@Serializable
data class WebPushKeys(val p256dh: String, val auth: String)

/**
 * What a web push carries to a browser, inside the push encryption (RFC 8291): how many messages the burst held ([messageCount]),
 * the newest one's topic, and that message exactly as the relay stores it (still sealed to its topic) when it fits, else none.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class WebPushPayload(
    @SerialName("message_count") val messageCount: Int,
    @SerialName("topic_id") val topicId: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val message: RelayMessage? = null,
)

@Serializable
data class AuthSessionResponse(@SerialName("account_id") val accountId: String, val email: String, val token: String, val vault: EncryptedVaultRecord)

@Serializable
data class AccountMeResponse(@SerialName("account_id") val accountId: String, val email: String, @SerialName("created_at_ms") val createdAtMs: Long)

/** The plans an account can be on (docs/PROTOCOL.md §6, Plans). A server that sells nothing has every account on [FREE]. */
object AccountPlan {
    const val FREE = "free"
    const val PRO = "pro"
}

/**
 * `GET /v1/account`: the account, its [plan] and the caps that plan gives it (the same fields `GET /v1/config` has, which are the free
 * plan's), with what it uses of them. [planEndsAtMs] is the end of the period paid for (null: never paid), and [renews] whether a live
 * subscription will pay for the next one; [planGranted] that the server gives it Pro without a payment (`WHSP_PRO_EMAILS`, or the admin).
 * [todayMessageCount] counts the current UTC day, as the daily cap does. [admin] is true only for
 * the server's admin (`WHSP_ADMIN_EMAIL`).
 */
@Serializable
data class AccountStatus(
    @SerialName("account_id") val accountId: String,
    val email: String,
    @SerialName("created_at_ms") val createdAtMs: Long,
    val plan: String = AccountPlan.FREE,
    @SerialName("plan_ends_at_ms") val planEndsAtMs: Long? = null,
    val renews: Boolean = false,
    @SerialName("plan_granted") val planGranted: Boolean = false,
    @SerialName("max_topic_count") val maxTopicCount: Int,
    @SerialName("max_device_count") val maxDeviceCount: Int? = null,
    @SerialName("max_daily_message_count") val maxDailyMessageCount: Int? = null,
    @SerialName("max_ttl_seconds") val maxTtlSeconds: Int,
    @SerialName("topic_count") val topicCount: Int,
    @SerialName("today_message_count") val todayMessageCount: Int,
    val admin: Boolean = false,
)

/** One account in `GET /v1/admin/accounts`: metadata and counts only, never a vault, key or message. */
@Serializable
data class AdminAccount(
    val id: String,
    val email: String,
    @SerialName("created_at_ms") val createdAtMs: Long,
    @SerialName("last_active_at_ms") val lastActiveAtMs: Long? = null,
    val plan: String,
    /** `month` or `year`, from its newest payment; null when it never paid. */
    val interval: String? = null,
    @SerialName("plan_ends_at_ms") val planEndsAtMs: Long? = null,
    val renews: Boolean = false,
    /** Pro given by the server, not paid for (`WHSP_PRO_EMAILS`, or the admin). */
    @SerialName("plan_granted") val planGranted: Boolean = false,
    @SerialName("stripe_customer_id") val stripeCustomerId: String? = null,
    @SerialName("topic_count") val topicCount: Int,
    @SerialName("device_count") val deviceCount: Int,
    @SerialName("day_message_count") val dayMessageCount: Long,
    @SerialName("week_message_count") val weekMessageCount: Long,
    @SerialName("month_message_count") val monthMessageCount: Long,
)

/** Every account together, for the top of the admin page. */
@Serializable
data class AdminTotals(
    @SerialName("account_count") val accountCount: Int,
    @SerialName("pro_account_count") val proAccountCount: Int,
    @SerialName("monthly_count") val monthlyCount: Int,
    @SerialName("yearly_count") val yearlyCount: Int,
    @SerialName("topic_count") val topicCount: Long,
    @SerialName("device_count") val deviceCount: Long,
    @SerialName("day_message_count") val dayMessageCount: Long,
    @SerialName("week_message_count") val weekMessageCount: Long,
    @SerialName("month_message_count") val monthMessageCount: Long,
)

/**
 * A payment Stripe reported that no account here has: one no account could be matched to, or, when [accountDeleted], one whose
 * account was deleted since. The admin sorts it out in Stripe.
 */
@Serializable
data class AdminPayment(
    val id: String,
    @SerialName("customer_id") val customerId: String? = null,
    @SerialName("amount_cents") val amountCents: Long? = null,
    val currency: String? = null,
    @SerialName("paid_at_ms") val paidAtMs: Long,
    @SerialName("account_deleted") @EncodeDefault(EncodeDefault.Mode.ALWAYS) val accountDeleted: Boolean = false,
)

/** A Stripe subscription still billing whose account was deleted: the server can't cancel it, so the admin does, in Stripe. */
@Serializable
data class AdminSubscription(val id: String, @SerialName("customer_id") val customerId: String? = null)

/** `GET /v1/admin/accounts`. */
@Serializable
data class AdminAccountList(
    val accounts: List<AdminAccount>,
    val totals: AdminTotals,
    @SerialName("unmatched_payments") val unmatchedPayments: List<AdminPayment> = emptyList(),
    @SerialName("live_deleted_subscriptions") val liveDeletedSubscriptions: List<AdminSubscription> = emptyList(),
)

@Serializable
data class PutVaultRequest(
    @SerialName("expected_revision") val expectedRevision: Long,
    @SerialName("encrypted_vault") val encryptedVault: String,
    @SerialName("password_wrapped_key") val passwordWrappedKey: String? = null,
    @SerialName("recovery_wrapped_key") val recoveryWrappedKey: String? = null,
)

@Serializable
data class RecoveryChallengeRequest(val email: String, @SerialName("recovery_auth_key") val recoveryAuthKey: String)

@Serializable
data class RecoveryChallengeResponse(@SerialName("account_id") val accountId: String, val email: String, val vault: EncryptedVaultRecord)

@Serializable
data class RecoveryCompleteRequest(
    val email: String,
    @SerialName("recovery_auth_key") val recoveryAuthKey: String,
    @SerialName("new_auth_key") val newAuthKey: String,
    @SerialName("new_recovery_auth_key") val newRecoveryAuthKey: String,
    @SerialName("encrypted_vault") val encryptedVault: String,
    @SerialName("new_password_wrapped_key") val newPasswordWrappedKey: String,
    @SerialName("new_recovery_wrapped_key") val newRecoveryWrappedKey: String,
)

/** Ephemeral P-256 keypair used by `whsp login` for zero-knowledge browser-to-CLI pairing. */
@Serializable
data class PairingKeyPair(val publicKey: String, val privateKey: String)

/**
 * One device of the account in `GET /v1/account/devices`: its [id], [platform] (`android`, `ios` or `web`), [sealedName] (null when
 * it registered without one), when it was first registered ([createdAtMs]) and last registered again ([registeredAtMs], how recently
 * it was active), and when the sweep deletes it unless it registers again ([expiresAtMs]). Never its push token or keys.
 */
@Serializable
data class AccountDevice(
    val id: String,
    val platform: String,
    @SerialName("sealed_name") val sealedName: String? = null,
    @SerialName("created_at_ms") val createdAtMs: Long,
    @SerialName("registered_at_ms") val registeredAtMs: Long,
    @SerialName("expires_at_ms") val expiresAtMs: Long,
)

/**
 * `GET /v1/account/devices`: the account's [devices], least recently active last, and [maxDeviceCount], the most it may register
 * (null: no cap).
 */
@Serializable
data class AccountDeviceList(val devices: List<AccountDevice>, @SerialName("max_device_count") val maxDeviceCount: Int? = null)

/** Client-encrypted pairing payload transferred through `whsp-server` only as ciphertext. */
@Serializable
data class DeviceBundlePayload(
    @SerialName("account_id") val accountId: String,
    val email: String,
    val token: String,
    @SerialName("vault_data_key") val vaultDataKey: String,
)

/** The CLI's name never reaches the server: it travels in the pairing URL's fragment, beside the public key (docs/PROTOCOL.md §5). */
@Serializable
data class DevicePairStartRequest(@SerialName("cli_public_key") val cliPublicKey: String)

@Serializable
data class DevicePairStartResponse(
    @SerialName("pairing_id") val pairingId: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("expires_at_ms") val expiresAtMs: Long,
)

@Serializable
data class DevicePairLookupResponse(
    @SerialName("pairing_id") val pairingId: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("cli_public_key") val cliPublicKey: String,
    @SerialName("expires_at_ms") val expiresAtMs: Long,
    val status: String,
)

@Serializable
data class DeviceMintTokenRequest(@SerialName("user_code") val userCode: String)

@Serializable
data class DeviceMintTokenResponse(
    @SerialName("cli_session_token") val cliSessionToken: String,
    @SerialName("cli_public_key") val cliPublicKey: String,
    @SerialName("pairing_id") val pairingId: String,
)

@Serializable
data class DevicePairApproveRequest(@SerialName("user_code") val userCode: String, @SerialName("sealed_bundle") val sealedBundle: String)

@Serializable
data class DevicePairPollResponse(val status: String, @SerialName("sealed_bundle") val sealedBundle: String? = null)

/**
 * Every refusal from the HTTP API: [error] is a stable `snake_case` code a client acts on (listed in `docs/PROTOCOL.md`, Errors),
 * [message] a sentence for people that may change, and on a `*_limit` refusal [limit], the cap that was reached. On
 * `426 update_required`, [minVersion] is the version the client needs and [platform] the platform it named (absent when it named
 * none: a client from before the header).
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class RelayError(
    val error: String,
    val message: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val limit: Int? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val platform: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("min_version") val minVersion: String? = null,
)

/** Simple health check response from `GET /health`. */
@Serializable
data class HealthStatus(val status: String, val service: String)

/** Wire protocol constants and limits shared across relay, CLI, web, and mobile clients. */
object WhspProtocol {
    const val VERSION: Int = 1

    /** The Topic Vault format this client reads and writes; a vault with a higher `version` it only reads. */
    const val VAULT_VERSION: Int = 1

    /**
     * The most topics a server registers to one account (`403 topic_limit` past it), and the most devices it registers for push
     * (`403 device_limit`), unless its operator lowers them (`WHSP_MAX_TOPICS`, `WHSP_MAX_DEVICES`; `GET /v1/config` says).
     */
    const val MAX_TOPICS_PER_ACCOUNT: Int = 100
    const val MAX_DEVICES_PER_ACCOUNT: Int = 20

    /** The longest device name a client seals ([WhspAccountCrypto.sealDeviceName]), in characters. */
    const val MAX_DEVICE_NAME_LENGTH: Int = 100
    const val PUB_PREFIX: String = "whsp_pub_"
    const val SEC_PREFIX: String = "whsp_sec_"
    const val REC_PREFIX: String = "whsp_rec_"
    const val PAIR_PUB_PREFIX: String = "whsp_pair_pub_"
    const val PAIR_SEC_PREFIX: String = "whsp_pair_sec_"
    const val TOKEN_PREFIX: String = "whsp_tok_"

    /** A webhook topic's token: this, then Base64URL (no padding) of [WEBHOOK_TOKEN_BYTES] random bytes the client makes. */
    const val HOOK_PREFIX: String = "whsp_hook_"
    const val WEBHOOK_TOKEN_BYTES: Int = 32

    /** The largest body `POST /v1/hook/{token}` takes, in bytes (`413 payload_too_large` past it). */
    const val MAX_WEBHOOK_BODY_BYTES: Int = 32_768

    /**
     * The largest body a URL naming a template takes: a service's own JSON carries far more than its message (GitHub's repeats
     * the repository whole), and only the message is kept.
     */
    const val MAX_TEMPLATE_BODY_BYTES: Int = 1_048_576
    const val PBKDF2_ITERATIONS: Int = 600_000

    /** How long the relay keeps a message: at least an hour, three days unless the publisher says otherwise. */
    const val MIN_TTL_SECONDS: Int = 3_600
    const val DEFAULT_TTL_SECONDS: Int = 259_200

    /**
     * The longest a relay keeps a message unless its operator changes it (`WHSP_MAX_TTL`, from [MIN_TTL_SECONDS] to
     * [MAX_TTL_CEILING_SECONDS]); a longer lifetime is shortened to the relay's longest.
     */
    const val MAX_TTL_SECONDS: Int = 604_800
    const val MAX_TTL_CEILING_SECONDS: Int = 2_592_000
    const val MAX_CIPHERTEXT_CHARS: Int = 65_536

    /** The most changes one `GET /v1/account/sync` page holds, and how many when the client doesn't say. */
    const val MAX_SYNC_PAGE: Int = 500
    const val DEFAULT_SYNC_PAGE: Int = 200

    /** The most messages one `GET /v1/account/messages` page holds, and how many when the client doesn't say. */
    const val MAX_HISTORY_PAGE: Int = 200
    const val DEFAULT_HISTORY_PAGE: Int = 50
    const val DEFAULT_SERVER_URL: String = "https://whsp.dev"
}
