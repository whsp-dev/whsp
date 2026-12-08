package dev.whsp.server

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.curl.Curl

/** Reads the certificates from wherever this distribution keeps them ([systemCaBundle]). */
actual fun httpClient(configure: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(Curl) {
    engine { systemCaBundle()?.let { caInfo = it } }
    configure()
}
