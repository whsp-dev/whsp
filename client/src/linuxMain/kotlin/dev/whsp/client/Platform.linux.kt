package dev.whsp.client

import dev.whsp.core.WhspClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.curl.Curl

/**
 * The curl engine's bundled OpenSSL skips the system's `openssl.cnf` (`src/nativeInterop/cinterop/opensslconf.def` says why) and
 * reads the certificates from wherever this distribution keeps them ([systemCaBundle]).
 */
actual fun whspHttpClient(client: WhspClient): HttpClient = HttpClient(Curl) {
    engine { systemCaBundle()?.let { caInfo = it } }
    configureWhsp(client)
}

internal actual fun networkReason(e: Throwable): String? = e.message
