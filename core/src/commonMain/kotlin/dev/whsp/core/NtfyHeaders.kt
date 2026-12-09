package dev.whsp.core

import kotlin.io.encoding.Base64

/**
 * What ntfy's headers say about a webhook message (docs/PROTOCOL.md §3, Webhooks): many tools that "support ntfy" send the text as
 * the body and the rest as `Title`, `Priority`, `Tags` and `Click` headers, under ntfy's names and aliases (a bare `Priority`
 * only when it reads as ntfy's: it's HTTP's too). `Message` gives the text when the body is empty. A value may be RFC 2047-encoded
 * (`=?UTF-8?B?…?=`), as ntfy takes it for text that isn't ASCII. Query parameters are never read: query strings end up in proxies'
 * access logs.
 */
internal class NtfyHeaders(val title: String?, val message: String?, val priority: Int?, val tags: List<String>?, val clickUrl: String?) {
    companion object {
        private val TITLE = listOf("X-Title", "Title", "t")
        private val MESSAGE = listOf("X-Message", "Message", "m")
        private val PRIORITY = listOf("X-Priority", "prio", "p")

        // A bare `Priority` header is also HTTP's own (RFC 9218): browsers send `Priority: u=3, i` on every request. It's ntfy's
        // only when it reads as one, and otherwise ignored, never refused.
        private const val HTTP_PRIORITY = "Priority"
        private val TAGS = listOf("X-Tags", "Tags", "Tag", "ta")
        private val CLICK = listOf("X-Click", "Click")
        private val ENCODED_WORD = Regex("""=\?([^?]+)\?([BbQq])\?([^?]*)\?=""")
        private const val FIRST_NON_ASCII = 0x80
        private const val LAST_BYTE = 0xFF
        private val BETWEEN_ENCODED_WORDS = Regex("""(\?=)\s+(=\?)""")

        /** The headers [header] finds (by name, case ignored); each a [WebhookPayloadException] naming the header when it's wrong. */
        fun read(header: (String) -> String?): NtfyHeaders {
            fun first(names: List<String>): String? = names.firstNotNullOfOrNull(header)?.let(::decode)?.trim()?.takeIf { it.isNotEmpty() }
            val priority = first(PRIORITY)?.let {
                WebhookPayload.parsePriority(it)
                    ?: WebhookPayload.refuse("Priority", "the Priority header is 1 to 5, or min, low, default, high, max or urgent")
            } ?: first(listOf(HTTP_PRIORITY))?.let(WebhookPayload::parsePriority)
            val click = first(CLICK)?.also {
                if (!WebhookPayload.isHttpUrl(it)) WebhookPayload.refuse("Click", "the Click header is an https or http URL")
            }
            return NtfyHeaders(
                title = first(TITLE),
                message = first(MESSAGE),
                priority = priority,
                tags = first(TAGS)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() },
                clickUrl = click,
            )
        }

        /**
         * [value] as the sender meant it: RFC 2047 encoded words in UTF-8 decoded, and a value whose characters are all bytes
         * (a server reading headers as ISO-8859-1) read again as UTF-8 when they are UTF-8. Anything else is kept as it is.
         */
        internal fun decode(value: String): String {
            val words = if ("=?" in value) BETWEEN_ENCODED_WORDS.replace(value, "$1$2") else value
            val decoded = ENCODED_WORD.replace(words) { match ->
                val (charset, encoding, text) = match.destructured
                if (!charset.equals("utf-8", ignoreCase = true)) return@replace match.value
                val bytes = if (encoding.equals("b", ignoreCase = true)) base64(text) else quotedPrintable(text)
                bytes?.let(::utf8) ?: match.value
            }
            if (decoded.all { it.code < FIRST_NON_ASCII } || decoded.any { it.code > LAST_BYTE }) return decoded
            return utf8(ByteArray(decoded.length) { decoded[it].code.toByte() }) ?: decoded
        }

        private fun base64(text: String): ByteArray? = try {
            Base64.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(text)
        } catch (_: IllegalArgumentException) {
            null
        }

        /** RFC 2047's Q encoding: `_` a space, `=XX` a byte in hex. */
        private fun quotedPrintable(text: String): ByteArray? {
            val out = ArrayList<Byte>(text.length)
            var i = 0
            while (i < text.length) {
                val c = text[i]
                when {
                    c == '_' -> out += ' '.code.toByte()
                    c == '=' -> {
                        out += text.substring(i + 1, minOf(i + 3, text.length)).takeIf { it.length == 2 }?.toIntOrNull(16)?.toByte() ?: return null
                        i += 2
                    }
                    else -> out += c.code.toByte()
                }
                i++
            }
            return out.toByteArray()
        }

        private fun utf8(bytes: ByteArray): String? = try {
            bytes.decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            null
        }
    }
}
