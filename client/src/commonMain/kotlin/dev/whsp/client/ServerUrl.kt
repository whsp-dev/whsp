package dev.whsp.client

/** A relay's base URL: `http` or `https`, without a trailing slash. */
class ServerUrl private constructor(val http: String) {
    val ws: String get() = "ws" + http.removePrefix("http")

    override fun toString() = http

    companion object {
        /** [raw] trimmed and without a trailing slash, or null when it isn't an `http://` or `https://` URL with a host. */
        fun parseOrNull(raw: String): ServerUrl? {
            val url = raw.trim().trimEnd('/')
            val host = url.substringAfter("://", "")
            if (!(url.startsWith("http://") || url.startsWith("https://")) || host.isEmpty()) return null
            return ServerUrl(url)
        }

        fun parse(raw: String): ServerUrl = requireNotNull(parseOrNull(raw)) { "not an http:// or https:// URL: '$raw'" }
    }
}
