package dev.whsp.ui.components.platform

import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The name the page finds the app under (`window.whspApp`), as web/src/routes/human-check/+page.svelte has it. */
internal const val HUMAN_CHECK_BRIDGE = "whspApp"

/** A message from the page: `{"type":"token","token":"…"}`, `{"type":"expired"}` or `{"type":"error"}`. */
@Serializable
private class PageMessage(val type: String, val token: String? = null)

private val pageJson = Json { ignoreUnknownKeys = true }

// Its messages' types, as the page has them.
private const val TOKEN = "token"
private const val EXPIRED = "expired"
private const val ERROR = "error"

/** What one message from the human check's page means, or null for anything that isn't one of its own. */
internal fun humanCheckEventOf(data: String?): HumanCheckEvent? {
    val message = try {
        pageJson.decodeFromString(PageMessage.serializer(), data ?: return null)
    } catch (e: SerializationException) {
        // Not the page's own message: ignored. The class alone, since the message would quote it (a Turnstile token, perhaps).
        log.i { "a message from the human check's page that isn't one of its own was ignored (${e::class.simpleName})" }
        return null
    } catch (e: IllegalArgumentException) {
        log.i { "a message from the human check's page that isn't one of its own was ignored (${e::class.simpleName})" }
        return null
    }
    return when (message.type) {
        TOKEN -> message.token?.takeIf { it.isNotEmpty() }?.let { HumanCheckEvent.Passed(it) }
        EXPIRED -> HumanCheckEvent.Expired
        ERROR -> HumanCheckEvent.Failed
        else -> null
    }
}

private val log = WhspLog.logger(LogTag.UI)
