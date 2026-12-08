package dev.whsp.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.curl.Curl

/** The curl engine's bundled OpenSSL skips the system's `openssl.cnf`: `src/nativeInterop/cinterop/opensslconf.def` says why. */
actual fun whspHttpClient(): HttpClient = HttpClient(Curl) { configureWhsp() }

internal actual fun networkReason(e: Throwable): String? = e.message
