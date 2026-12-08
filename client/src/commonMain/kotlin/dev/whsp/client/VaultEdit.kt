package dev.whsp.client

import dev.whsp.core.NewerVaultException
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A decrypted vault at the revision it was read at: the JSON it holds, every field kept, and the [vault] this client reads from it.
 * Changes are made to [json] ([VaultChange]), so a field a newer client added survives this one writing the vault
 * (docs/PROTOCOL.md §4).
 */
class VaultSnapshot(val revision: Long, val json: JsonObject) {
    constructor(revision: Long, vault: TopicVault) : this(revision, whspJson.encodeToJsonElement(vault).jsonObject)

    val vault: TopicVault = whspJson.decodeFromJsonElement(json)
    val topics: List<VaultTopic> get() = vault.topics
}

/** One change a client makes to a vault, applied to its JSON so everything else in it stays as it was. */
sealed interface VaultChange {
    class Add(val topic: VaultTopic) : VaultChange

    class Remove(val topicId: String) : VaultChange

    class SetMuted(val topicId: String, val muted: Boolean) : VaultChange

    /** Names topic [topicId] [name], trimmed; [TopicNames] says whether the vault takes it. */
    class Rename(val topicId: String, val name: String) : VaultChange

    /** Keeps [webhookToken], a new token this client made, as webhook topic [topicId]'s: saved here before the server is told. */
    class SetWebhookToken(val topicId: String, val webhookToken: String) : VaultChange

    /** [vault] with this change made and `updated_at_ms` set to [nowMs]. */
    fun applyTo(vault: JsonObject, nowMs: Long): JsonObject {
        val topics = (vault[TOPICS] as? JsonArray).orEmpty()
        val changed = when (this) {
            is Add -> topics + whspJson.encodeToJsonElement(topic)
            is Remove -> topics.filter { topicIdOf(it) != topicId }
            // The topic's other fields, known or not, stay as they were.
            is SetMuted -> topics.map { it.withField(topicId, "muted", JsonPrimitive(muted)) }
            is Rename -> topics.map { it.withField(topicId, "name", JsonPrimitive(name.trim())) }
            is SetWebhookToken -> topics.map { it.withField(topicId, "webhook_token", JsonPrimitive(webhookToken)) }
        }
        return JsonObject(vault + mapOf(TOPICS to JsonArray(changed), "updated_at_ms" to JsonPrimitive(nowMs)))
    }

    private fun JsonElement.withField(topicId: String, key: String, value: JsonPrimitive): JsonElement =
        if (this is JsonObject && topicIdOf(this) == topicId) JsonObject(this + (key to value)) else this

    private fun topicIdOf(topic: JsonElement): String? = (topic as? JsonObject)?.get("topic_id")?.jsonPrimitive?.contentOrNull

    private companion object {
        const val TOPICS = "topics"
    }
}

/** Why a topic name can't be used. */
enum class TopicNameProblem { BLANK, TOO_LONG, TAKEN }

/** The rules for a topic's name the web has (web/src/lib/app/vault.ts): trimmed, 1 to [MAX] characters as people see them, unique ignoring case. */
object TopicNames {
    const val MAX = 64

    /** What's wrong with [name] among [topics] (ignoring topic [exceptId], the one being renamed), or null. */
    fun problem(topics: List<VaultTopic>, name: String, exceptId: String? = null): TopicNameProblem? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> TopicNameProblem.BLANK
            graphemeCount(trimmed) > MAX -> TopicNameProblem.TOO_LONG
            topics.any { it.topicId != exceptId && it.name.lowercase() == trimmed.lowercase() } -> TopicNameProblem.TAKEN
            else -> null
        }
    }
}

/** How many tries [editVault] makes before it gives up on a vault that keeps changing elsewhere. */
const val VAULT_EDIT_TRIES = 5

/** Another device wrote the vault on every one of [tries] tries: nothing was saved. */
class VaultKeptChanging(val tries: Int) : Exception("the vault kept changing on another device while this was saved ($tries tries)")

/**
 * Makes the change [change] returns for the vault [read] gives and saves it with [write] (which sends `expected_revision`, the
 * snapshot's revision). When another device wrote first (`409 vault_conflict`), [read] runs again and [change] is asked again, up to
 * [tries] times; [change] returns null when there's nothing to change. The change made, or null.
 *
 * A vault a newer whsp wrote is never written: [NewerVaultException]. Every try that fails on a conflict: [VaultKeptChanging]. Other
 * refusals go up as they are.
 */
suspend fun editVault(
    read: suspend () -> VaultSnapshot,
    write: suspend (current: VaultSnapshot, changed: JsonObject) -> Unit,
    nowMs: () -> Long,
    tries: Int = VAULT_EDIT_TRIES,
    change: (VaultSnapshot) -> VaultChange?,
): VaultChange? {
    repeat(tries) {
        val current = read()
        if (!current.vault.isEditable) throw NewerVaultException(current.vault.version)
        val wanted = change(current) ?: return null
        try {
            write(current, wanted.applyTo(current.json, nowMs()))
            return wanted
        } catch (e: ServerRefusal) {
            if (e.code != ErrorCode.VAULT_CONFLICT) throw e
        }
    }
    throw VaultKeptChanging(tries)
}

/**
 * How many characters a person sees in [text]: a letter with its accents, a flag or an emoji with its modifiers and joiners count
 * once, as the web counts them with `Intl.Segmenter`. Kotlin's common library has no segmenter, so this follows the rules that
 * matter for a name (combining marks, variation selectors, skin tones, tags, zero-width joiners, regional-indicator pairs, CR LF).
 */
fun graphemeCount(text: String): Int {
    var count = 0
    var previous = -1
    var joinNext = false
    var regionalRun = 0
    var i = 0
    while (i < text.length) {
        val cp = codePointAt(text, i)
        i += if (cp > Char.MAX_VALUE.code) 2 else 1
        val regional = cp in REGIONAL_INDICATORS
        val extends = joinNext || isExtending(cp) || (previous == CR && cp == LF) || (regional && regionalRun % 2 == 1)
        if (!extends) count++
        regionalRun = if (regional) regionalRun + 1 else 0
        joinNext = cp == ZWJ
        previous = cp
    }
    return count
}

private const val CR = 0x0D
private const val LF = 0x0A
private const val ZWJ = 0x200D
private val REGIONAL_INDICATORS = 0x1F1E6..0x1F1FF
private const val SURROGATE_BITS = 10
private const val SUPPLEMENTARY_START = 0x10000

private fun codePointAt(text: String, i: Int): Int {
    val high = text[i]
    if (high.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
        return ((high.code - Char.MIN_HIGH_SURROGATE.code) shl SURROGATE_BITS) + (text[i + 1].code - Char.MIN_LOW_SURROGATE.code) + SUPPLEMENTARY_START
    }
    return high.code
}

/** A code point that belongs to the character before it. */
private fun isExtending(cp: Int): Boolean = when {
    cp == ZWJ -> true
    cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF -> true // variation selectors
    cp in 0x1F3FB..0x1F3FF -> true // skin tones
    cp in 0xE0020..0xE007F -> true // tags (subdivision flags)
    cp <= Char.MAX_VALUE.code -> cp.toChar().category.let {
        it == CharCategory.NON_SPACING_MARK || it == CharCategory.ENCLOSING_MARK || it == CharCategory.COMBINING_SPACING_MARK
    }
    else -> cp in 0x1D165..0x1D169 || cp in 0x1D16D..0x1D172 // musical combining marks
}
