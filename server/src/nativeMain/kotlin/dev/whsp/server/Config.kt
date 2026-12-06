package dev.whsp.server

import dev.whsp.core.WhspProtocol
import kotlinx.cinterop.toKString
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import platform.posix.getenv

/** Wall clock in epoch milliseconds; tests pass a fixed or stepped one. */
fun interface Clock {
    fun nowMs(): Long

    companion object {
        val System = Clock { kotlin.time.Clock.System.now().toEpochMilliseconds() }
    }
}

/**
 * Run-time settings, from `WHSP_*` environment variables (flags `--host` / `--port` override those two):
 *
 * - `WHSP_HOST` (`127.0.0.1`), `WHSP_PORT` (`8080`)
 * - `WHSP_DATA_DIR` (`./data`): where `whsp.db` lives
 * - `WHSP_ALLOW_SIGNUP` (`true`): set `false` on a private server once your own account exists
 * - `WHSP_TURNSTILE_SITE_KEY` + `WHSP_TURNSTILE_SECRET`: require a Cloudflare Turnstile pass on signup (both or neither)
 * - `WHSP_WEB_DIR`: a built `web/` (`web/build`) to serve the site and `/app` from the same origin
 * - `WHSP_CORS_ORIGINS`: comma-separated origins allowed to call the API from a browser on another origin
 * - `WHSP_TRUSTED_PROXIES`: comma-separated reverse-proxy addresses or IPv4 ranges whose `Forwarded` / `X-Forwarded-For` name the
 *   client (for rate limits); unset, the address that connected is the client
 * - `WHSP_MAX_TTL` (`7d`): the longest a message may be kept, in hours or days (`14d`), from `7d` up to `30d`
 * - `WHSP_FCM_CREDENTIALS`: a Firebase service account's JSON file, to wake phones through FCM; unset, push is off
 * - `WHSP_FCM_PROJECT`: the Firebase project the app's tokens belong to, when not the service account's own `project_id`
 * - `WHSP_PUSH_CONTACT` (`https://whsp.dev`): a `mailto:` or `https:` URL browsers' push services may use to reach this server's owner
 */
data class ServerConfig(
    val host: String = "127.0.0.1",
    val port: Int = 8080,
    val dataDir: String = "data",
    val allowSignup: Boolean = true,
    val turnstileSiteKey: String? = null,
    val turnstileSecret: String? = null,
    val webDir: String? = null,
    val corsOrigins: List<String> = emptyList(),
    val trustedProxies: List<String> = emptyList(),
    val maxTtlSeconds: Int = WhspProtocol.MAX_TTL_SECONDS,
    val fcm: FcmSettings? = null,
    val pushContact: String = DEFAULT_PUSH_CONTACT,
) {
    init {
        require((turnstileSiteKey == null) == (turnstileSecret == null)) {
            "Set both WHSP_TURNSTILE_SITE_KEY and WHSP_TURNSTILE_SECRET, or neither"
        }
        require(maxTtlSeconds in WhspProtocol.MAX_TTL_SECONDS..WhspProtocol.MAX_TTL_CEILING_SECONDS) {
            "WHSP_MAX_TTL must be from 7d to 30d"
        }
        require(pushContact.startsWith("mailto:") || pushContact.startsWith("https://")) {
            "WHSP_PUSH_CONTACT must be a mailto: or https: URL"
        }
    }

    companion object {
        fun fromEnvironment(args: Array<String>): ServerConfig {
            fun env(name: String): String? = getenv(name)?.toKString()?.trim()?.ifEmpty { null }
            fun list(value: String?): List<String> = value?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

            var host = env("WHSP_HOST") ?: "127.0.0.1"
            var port = env("WHSP_PORT")?.toIntOrNull() ?: 8080
            var idx = 0
            while (idx < args.size) {
                when (args[idx]) {
                    "--host" -> if (idx + 1 < args.size) host = args[++idx]
                    "--port" -> if (idx + 1 < args.size) port = args[++idx].toIntOrNull() ?: port
                }
                idx++
            }
            val trustedProxies = list(env("WHSP_TRUSTED_PROXIES"))
            trustedProxies.firstOrNull { !TrustedProxies.isValidEntry(it) }?.let {
                throw IllegalArgumentException("WHSP_TRUSTED_PROXIES: $it is not an address or an IPv4 range like 10.0.0.0/8")
            }
            return ServerConfig(
                host = host,
                port = port,
                dataDir = env("WHSP_DATA_DIR") ?: "data",
                allowSignup = env("WHSP_ALLOW_SIGNUP")?.lowercase()?.let { it !in setOf("false", "0", "no") } ?: true,
                turnstileSiteKey = env("WHSP_TURNSTILE_SITE_KEY"),
                turnstileSecret = env("WHSP_TURNSTILE_SECRET"),
                webDir = env("WHSP_WEB_DIR"),
                corsOrigins = list(env("WHSP_CORS_ORIGINS")).map { it.trimEnd('/') },
                trustedProxies = trustedProxies,
                maxTtlSeconds = env("WHSP_MAX_TTL")?.let(::parseMaxTtl) ?: WhspProtocol.MAX_TTL_SECONDS,
                fcm = fcmSettings(env("WHSP_FCM_CREDENTIALS"), env("WHSP_FCM_PROJECT")),
                pushContact = env("WHSP_PUSH_CONTACT") ?: DEFAULT_PUSH_CONTACT,
            )
        }

        /** Push through FCM when [credentialsPath] names a service-account file; null (push off) when it's unset. */
        fun fcmSettings(credentialsPath: String?, project: String?): FcmSettings? {
            if (credentialsPath == null) {
                require(project == null) { "WHSP_FCM_PROJECT needs WHSP_FCM_CREDENTIALS" }
                return null
            }
            val text = try {
                SystemFileSystem.source(Path(credentialsPath)).buffered().use { it.readString() }
            } catch (_: IOException) {
                throw IllegalArgumentException("WHSP_FCM_CREDENTIALS: can't read $credentialsPath")
            }
            val account = ServiceAccount.parse(text)
            // Read the key now, so a broken one stops the server at startup rather than at the first wake-up.
            Rs256Signer(account.privateKey)
            return FcmSettings(account, project ?: account.projectId)
        }

        /** `WHSP_MAX_TTL`: whole hours (`336h`) or days (`14d`), from 7 to 30 days. Clients send a lifetime up to it, never past. */
        fun parseMaxTtl(text: String): Int {
            val unit = when (text.lastOrNull()?.lowercaseChar()) {
                'h' -> SECONDS_PER_HOUR
                'd' -> SECONDS_PER_DAY
                else -> null
            }
            val seconds = unit?.let { text.dropLast(1).toIntOrNull()?.toLong()?.times(it) }
            if (seconds == null || seconds !in WhspProtocol.MAX_TTL_SECONDS..WhspProtocol.MAX_TTL_CEILING_SECONDS) {
                throw IllegalArgumentException("WHSP_MAX_TTL: $text is not from 7d to 30d, in hours or days (like 14d)")
            }
            return seconds.toInt()
        }

        /** Who a push service may write to about this server's web pushes, unless `WHSP_PUSH_CONTACT` says. */
        const val DEFAULT_PUSH_CONTACT = "https://whsp.dev"

        private const val SECONDS_PER_HOUR = 3_600L
        private const val SECONDS_PER_DAY = 86_400L
    }
}
