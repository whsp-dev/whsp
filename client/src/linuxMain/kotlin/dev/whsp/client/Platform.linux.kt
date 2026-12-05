package dev.whsp.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.curl.Curl

actual fun whspHttpClient(): HttpClient = HttpClient(Curl) { configureWhsp() }

internal actual fun networkReason(e: Throwable): String? = e.message
