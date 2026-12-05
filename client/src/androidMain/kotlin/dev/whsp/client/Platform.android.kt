package dev.whsp.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

actual fun whspHttpClient(): HttpClient = HttpClient(OkHttp) { configureWhsp() }

internal actual fun networkReason(e: Throwable): String? = e.message
