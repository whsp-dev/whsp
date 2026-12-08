package dev.whsp.client

import dev.whsp.core.WhspClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

actual fun whspHttpClient(client: WhspClient): HttpClient = HttpClient(OkHttp) { configureWhsp(client) }

internal actual fun networkReason(e: Throwable): String? = e.message
