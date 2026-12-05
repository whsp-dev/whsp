package dev.whsp.server

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.curl.Curl

actual fun httpClient(configure: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(Curl, configure)
