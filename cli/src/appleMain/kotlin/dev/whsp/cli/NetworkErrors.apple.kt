package dev.whsp.cli

import io.ktor.client.engine.darwin.DarwinHttpRequestException

/** The Darwin engine's message is the whole `NSError` dump; its localized description is the sentence a person needs. */
internal actual fun networkReason(e: Throwable): String? = (e as? DarwinHttpRequestException)?.origin?.localizedDescription ?: e.message
