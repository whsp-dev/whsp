package dev.whsp.client

import dev.whsp.core.WhspClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException

actual fun whspHttpClient(client: WhspClient): HttpClient = HttpClient(Darwin) { configureWhsp(client) }

/** The Darwin engine's message is the whole `NSError` dump; its localized description is the sentence a person needs. */
internal actual fun networkReason(e: Throwable): String? = (e as? DarwinHttpRequestException)?.origin?.localizedDescription ?: e.message
