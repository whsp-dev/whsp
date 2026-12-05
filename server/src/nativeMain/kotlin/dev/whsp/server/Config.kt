package dev.whsp.server

import kotlinx.cinterop.toKString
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
) {
    init {
        require((turnstileSiteKey == null) == (turnstileSecret == null)) {
            "Set both WHSP_TURNSTILE_SITE_KEY and WHSP_TURNSTILE_SECRET, or neither"
        }
    }

    companion object {
        fun fromEnvironment(args: Array<String>): ServerConfig {
            fun env(name: String): String? = getenv(name)?.toKString()?.trim()?.ifEmpty { null }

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
            return ServerConfig(
                host = host,
                port = port,
                dataDir = env("WHSP_DATA_DIR") ?: "data",
                allowSignup = env("WHSP_ALLOW_SIGNUP")?.lowercase()?.let { it !in setOf("false", "0", "no") } ?: true,
                turnstileSiteKey = env("WHSP_TURNSTILE_SITE_KEY"),
                turnstileSecret = env("WHSP_TURNSTILE_SECRET"),
                webDir = env("WHSP_WEB_DIR"),
                corsOrigins = env("WHSP_CORS_ORIGINS")?.split(',')?.map { it.trim().trimEnd('/') }?.filter { it.isNotEmpty() }.orEmpty(),
            )
        }
    }
}
