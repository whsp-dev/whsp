package dev.whsp.server

import dev.whsp.core.AccountDevice
import dev.whsp.core.AccountDeviceList
import dev.whsp.core.AccountMeResponse
import dev.whsp.core.AccountStatus
import dev.whsp.core.AccountTopic
import dev.whsp.core.AccountTopicsResponse
import dev.whsp.core.AdminAccount
import dev.whsp.core.AdminAccountList
import dev.whsp.core.AdminPayment
import dev.whsp.core.AdminSubscription
import dev.whsp.core.AdminTotals
import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.DeleteAccountRequest
import dev.whsp.core.DeviceBundlePayload
import dev.whsp.core.DeviceMintTokenRequest
import dev.whsp.core.DeviceMintTokenResponse
import dev.whsp.core.DevicePairApproveRequest
import dev.whsp.core.DevicePairLookupResponse
import dev.whsp.core.DevicePairPollResponse
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.DevicePairStartResponse
import dev.whsp.core.DeviceRegistration
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.HealthStatus
import dev.whsp.core.LivePingFrame
import dev.whsp.core.LiveSubscribeFrame
import dev.whsp.core.LoginRequest
import dev.whsp.core.MessagePage
import dev.whsp.core.MinVersions
import dev.whsp.core.NotificationAction
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PongEvent
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.RecoveryChallengeRequest
import dev.whsp.core.RecoveryChallengeResponse
import dev.whsp.core.RecoveryCompleteRequest
import dev.whsp.core.RelayError
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.SignupRequest
import dev.whsp.core.SyncPage
import dev.whsp.core.SyncedEvent
import dev.whsp.core.TopicErrorEvent
import dev.whsp.core.TopicRegistration
import dev.whsp.core.TopicRemovedEvent
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import dev.whsp.core.WebPushKeys
import dev.whsp.core.WebPushPayload
import dev.whsp.core.WebhookReceipt
import dev.whsp.core.WebhookTokenUpdate
import io.ktor.http.HttpStatusCode
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Holds the wire's naming rules (docs/PROTOCOL.md) and its error codes: every field of every model that crosses the wire, and
// every code the server can send, is checked here, so a change that breaks a rule fails. A rule that needs an exception gets it
// in the lists below, with its reason, never quietly.

/**
 * Every model that crosses the wire: requests, answers, and what clients seal for each other (a notification, the vault, the
 * pairing bundle), which the server never reads but every client must agree on. A new one is added here; the first test says
 * when one is missing.
 */
private val WIRE_MODELS: List<KSerializer<*>> = listOf(
    NotificationAction.serializer(), NotificationPayload.serializer(), PublishEnvelope.serializer(), RelayMessage.serializer(),
    VaultTopic.serializer(), TopicVault.serializer(), EncryptedVaultRecord.serializer(), ServerPublicConfig.serializer(),
    SignupRequest.serializer(), LoginRequest.serializer(), DeleteAccountRequest.serializer(), AuthSessionResponse.serializer(),
    AccountMeResponse.serializer(),
    PutVaultRequest.serializer(), RecoveryChallengeRequest.serializer(), RecoveryChallengeResponse.serializer(),
    RecoveryCompleteRequest.serializer(), DeviceBundlePayload.serializer(), DevicePairStartRequest.serializer(),
    DevicePairStartResponse.serializer(), DevicePairLookupResponse.serializer(), DeviceMintTokenRequest.serializer(),
    DeviceMintTokenResponse.serializer(), DevicePairApproveRequest.serializer(), DevicePairPollResponse.serializer(),
    RelayError.serializer(), HealthStatus.serializer(), RemovedEvent.serializer(), SyncedEvent.serializer(),
    TopicErrorEvent.serializer(), PongEvent.serializer(), LiveSubscribeFrame.serializer(), LivePingFrame.serializer(),
    TopicRemovedEvent.serializer(), SyncPage.serializer(), MessagePage.serializer(), DeviceRegistration.serializer(),
    WebPushKeys.serializer(), WebPushPayload.serializer(), AccountDevice.serializer(), AccountDeviceList.serializer(),
    TopicRegistration.serializer(), WebhookTokenUpdate.serializer(), AccountTopic.serializer(), AccountTopicsResponse.serializer(),
    WebhookReceipt.serializer(),
    MinVersions.serializer(), AccountStatus.serializer(), AdminAccount.serializer(), AdminTotals.serializer(), AdminPayment.serializer(),
    AdminSubscription.serializer(), AdminAccountList.serializer(),
)

/** @Serializable classes in WhspModels.kt that never cross the wire. */
private val NOT_WIRE = mapOf(
    "TopicKeyPair" to "a client's own keys in memory; serialised only into protocol/test-vectors.json",
    "PairingKeyPair" to "the CLI's ephemeral keys in memory; serialised only into protocol/test-vectors.json",
)

/** Numbers that are neither moments, lengths of time nor counts. */
private val PLAIN_NUMBERS = mapOf(
    "version" to "the protocol version, a number that only goes up",
    "priority" to "a level from 1 to 5, as ntfy has it",
    "revision" to "the vault's optimistic-lock counter, which only goes up",
    "expected_revision" to "the vault revision a client last read, sent back to lock against",
    "vault_revision" to "the vault revision a webhook token was read from, sent back to lock against",
    "seq" to "a change's number among its account's changes, which only goes up",
    "cursor" to "the seq a client asks for changes after",
    "since" to "a cursor, sent back",
    "limit" to "the cap a *_limit refusal reached; the code says what it counts",
    "amount_cents" to "a payment in its currency's smallest unit, as Stripe gives it",
)

/** Fields named `<thing>_id` inside that thing, where its own id would be `id`. */
private val OWN_IDS_BY_NAME = mapOf(
    "VaultTopic.topic_id" to "the topic id derived from its key, named topic_id everywhere it appears (paths, RelayMessage)",
    "AccountTopic.topic_id" to "the same topic id as VaultTopic's, which a client matches the vault's topics by",
)

/**
 * Fields that end in s and are not lists. `web_push_keys` is one object holding a browser subscription's two keys, the `keys` of
 * `PushSubscription.toJSON()`, and `push_keys` an iPhone's two in the same format. `min_versions` is one object holding a
 * version per platform, `ios` is a platform's name, `renews` says whether a plan's subscription pays for the next period, and
 * `totals` is one object of every account's counts.
 */
private val NOT_PLURALS = setOf("status", "web_push_keys", "push_keys", "min_versions", "ios", "renews", "totals")

/** Error codes outside the bad_ / invalid_ / _limit families, with the one status each has. */
private val NAMED_CODES = mapOf(
    "signup_closed" to 403,
    "captcha_failed" to 403,
    "topic_disabled" to 403,
    "not_found" to 404,
    "unknown_topic" to 404,
    "cursor_expired" to 410,
    "method_not_allowed" to 405,
    "email_taken" to 409,
    "vault_conflict" to 409,
    "topic_taken" to 409,
    "pairing_taken" to 409,
    "pairing_not_minted" to 409,
    "wrong_topic_kind" to 409,
    "webhook_token_differs" to 409,
    "webhook_token_taken" to 409,
    "payload_too_large" to 413,
    "update_required" to 426,
    "rate_limited" to 429,
    "server_error" to 500,
    "captcha_unavailable" to 503,
    "server_busy" to 503,
)

/** The status each refusal helper in ApiException.kt sends. */
private val HELPERS = mapOf("badRequest" to 400, "unauthorized" to 401, "forbidden" to 403, "notFound" to 404, "conflict" to 409)

private val SNAKE_CASE = Regex("^[a-z][a-z0-9]*(_[a-z0-9]+)*$")

private fun read(path: Path) = SystemFileSystem.source(path).buffered().use { it.readString() }

private val serverSources: Map<String, String> by lazy {
    val dir = Path(projectRoot, "server/src/nativeMain/kotlin/dev/whsp/server")
    SystemFileSystem.list(dir).filter { it.name.endsWith(".kt") }.associate { it.name to read(it) }
}

/** Every field in [descriptor] and the classes inside it, as "Class.field" to its descriptor. */
private fun fields(descriptor: SerialDescriptor, seen: MutableSet<String> = mutableSetOf()): List<Pair<String, SerialDescriptor>> {
    if (!seen.add(descriptor.serialName)) return emptyList()
    val owner = descriptor.serialName.substringAfterLast('.')
    return (0 until descriptor.elementsCount).flatMap { i ->
        val element = descriptor.getElementDescriptor(i)
        val inner = if (element.kind == StructureKind.LIST) element.getElementDescriptor(0) else element
        val nested = if (inner.kind == StructureKind.CLASS) fields(inner, seen) else emptyList()
        listOf("$owner.${descriptor.getElementName(i)}" to element) + nested
    }
}

private val allFields by lazy { WIRE_MODELS.flatMap { fields(it.descriptor) }.distinctBy { it.first } }

private val String.field get() = substringAfter('.')

private fun isNumber(d: SerialDescriptor) = d.kind == PrimitiveKind.LONG || d.kind == PrimitiveKind.INT

private val STATUS_BY_NAME = HttpStatusCode.allStatusCodes.associate { it.description.replace(" ", "") to it.value }

private val HELPER_CALL = Regex("""\b(${HELPERS.keys.joinToString("|")})\(\s*"([^"]*)"""")
private val EXCEPTION_CALL = Regex("""\bApiException\(\s*HttpStatusCode\.(\w+),\s*"([^"]*)"""")
private val ERROR_BODY = Regex("""HttpStatusCode\.(\w+),\s*RelayError\(\s*"([^"]*)"""")

/** The error codes the server sends, with their status and the file, as written in the sources. */
private fun errorCodes(): List<Triple<String, Int, String>> = serverSources.flatMap { (file, text) ->
    fun status(name: String) = STATUS_BY_NAME[name] ?: error("Unknown status HttpStatusCode.$name")
    HELPER_CALL.findAll(text).map { Triple(it.groupValues[2], HELPERS.getValue(it.groupValues[1]), file) } +
        EXCEPTION_CALL.findAll(text).map { Triple(it.groupValues[2], status(it.groupValues[1]), file) } +
        ERROR_BODY.findAll(text).map { Triple(it.groupValues[2], status(it.groupValues[1]), file) }
}

/** The PROTOCOL.md Errors table, as code to status. */
private fun documentedCodes(): Map<String, Int> {
    val table = read(Path(projectRoot, "docs/PROTOCOL.md")).substringAfter("\n### Errors\n").substringBefore("\n#")
    return Regex("""^\| (\d{3}) \| `([^`]+)` \|""", RegexOption.MULTILINE).findAll(table)
        .associate { it.groupValues[2] to it.groupValues[1].toInt() }
}

class ApiConventionsTest {
    @Test
    fun `every serializable model is checked here or named as not crossing the wire`() {
        val source = read(Path(projectRoot, "core/src/commonMain/kotlin/dev/whsp/core/WhspModels.kt"))
        // A live event's serial name is its `type` (`message` for RelayMessage), which is what its descriptor gives.
        val declared = Regex("""(?:@SerialName\("([^"]+)"\)\s+)?@Serializable\s+data (?:class|object) (\w+)""").findAll(source)
            .map { it.groupValues[1].ifEmpty { it.groupValues[2] } }.toSet()
        val listed = WIRE_MODELS.map { it.descriptor.serialName.substringAfterLast('.') }.toSet()
        assertEquals(emptySet(), declared - listed - NOT_WIRE.keys, "add these to WIRE_MODELS, or to NOT_WIRE with why")
        assertEquals(emptySet(), (listed + NOT_WIRE.keys) - declared, "these are listed but not declared in WhspModels.kt")
    }

    @Test
    fun `field names are snake_case`() {
        assertEquals(emptyList(), allFields.map { it.first }.filterNot { SNAKE_CASE.matches(it.field) })
    }

    @Test
    fun `moments end in _at_ms and are whole numbers`() {
        val wrong = allFields.filter { (name, d) ->
            val field = name.field
            val moment = field.endsWith("_at_ms")
            val looksLikeOne = listOf("_at", "_ms", "_time", "_date", "_on").any { field.endsWith(it) } || field in setOf("at", "time")
            (moment && d.kind != PrimitiveKind.LONG) || (!moment && looksLikeOne)
        }
        assertEquals(emptyList(), wrong.map { it.first }, "a moment is epoch milliseconds named ..._at_ms")
    }

    @Test
    fun `a number is a moment a length of time a count or a named exception`() {
        val wrong = allFields.filter { (name, d) ->
            val field = name.field
            isNumber(d) && field !in PLAIN_NUMBERS && listOf("_at_ms", "_seconds", "_count").none { field.endsWith(it) }
        }
        assertEquals(emptyList(), wrong.map { it.first }, "name it ..._at_ms, ..._seconds or ..._count, or add it to PLAIN_NUMBERS with why")
    }

    @Test
    fun `ids end in _id and are text and a thing's own is id`() {
        val notText = allFields.filter { (name, d) -> (name.field == "id" || name.field.endsWith("_id")) && d.kind != PrimitiveKind.STRING }
        assertEquals(emptyList(), notText.map { it.first })
        val ownByName = allFields.map { it.first }.filter { name ->
            val thing = name.substringBefore('.').split(Regex("(?=[A-Z])")).last().lowercase()
            name.field == "${thing}_id" && name !in OWN_IDS_BY_NAME
        }
        assertEquals(emptyList(), ownByName, "a thing's own id is id; add it to OWN_IDS_BY_NAME with why")
    }

    @Test
    fun `yes or no fields are plain words`() {
        val wrong = allFields.filter { (name, _) -> Regex("^(is|has)_").containsMatchIn(name.field) }
        assertEquals(emptyList(), wrong.map { it.first }, "allow_signup, muted: never is_muted")
    }

    @Test
    fun `a plural is always a list and a list is always a plural`() {
        val wrong = allFields.filter { (name, d) ->
            val field = name.field
            val list = d.kind == StructureKind.LIST
            // A number ending in s is a unit (ttl_seconds), never a list.
            (list && !field.endsWith("s")) || (!list && !isNumber(d) && field.endsWith("s") && field !in NOT_PLURALS)
        }
        assertEquals(emptyList(), wrong.map { it.first }, "a list is named as a plural; anything else that ends in s goes in NOT_PLURALS")
    }

    @Test
    fun `every refusal names its code as a literal`() {
        val calls = Regex("""\b(${HELPERS.keys.joinToString("|")}|ApiException|RelayError)\(""")
        // The helpers themselves, and StatusPages passing an ApiException's code through, are the only calls without one.
        val passThrough = setOf("RelayError(e.code, e.message, e.limit, e.platform, e.minVersion)")
        val wrong = serverSources.filterKeys { it != "ApiException.kt" }.flatMap { (file, text) ->
            val named = listOf(HELPER_CALL, EXCEPTION_CALL, ERROR_BODY).flatMap { regex -> regex.findAll(text).map { it.range } }
            calls.findAll(text).mapNotNull { call ->
                val at = call.range.first
                val line = text.substring(at, text.indexOf('\n', at)).trim()
                if (named.any { at in it } || passThrough.any { line.startsWith(it) }) null else "$file: $line"
            }
        }
        assertEquals(emptyList(), wrong)
    }

    @Test
    fun `every error code is in its family with the family's status`() {
        val codes = errorCodes()
        assertTrue(codes.size > 30, "the scan found only ${codes.size} refusals; it has stopped matching how they are written")
        val wrong = codes.mapNotNull { (code, status, file) ->
            val expected = when {
                !SNAKE_CASE.matches(code) -> -1
                code.startsWith("bad_") -> 400
                code.startsWith("invalid_") -> 401
                code.endsWith("_limit") -> 403
                else -> NAMED_CODES[code]
            }
            when (expected) {
                -1 -> "$code ($file) is not snake_case"
                null -> "$code ($file): not bad_*, invalid_* or *_limit; name it in a family or add it to NAMED_CODES"
                status -> null
                else -> "$code ($file) is $status, its family is $expected"
            }
        }
        assertEquals(emptyList(), wrong.distinct())
    }

    @Test
    fun `the protocol's errors table lists every code the server sends and no other`() {
        val sent = errorCodes().associate { it.first to it.second }
        val documented = documentedCodes()
        assertEquals(emptySet(), sent.keys - documented.keys, "add these to the Errors table in docs/PROTOCOL.md")
        assertEquals(emptySet(), documented.keys - sent.keys, "the Errors table in docs/PROTOCOL.md lists these, but nothing sends them")
        val statuses = sent.filter { (code, status) -> documented[code] != null && documented[code] != status }
        assertEquals(emptyMap(), statuses, "these are sent with a status other than the one docs/PROTOCOL.md gives")
    }
}
