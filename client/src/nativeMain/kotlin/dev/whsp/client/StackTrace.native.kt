package dev.whsp.client

/** Kotlin/Native has no stack trace to set: a redacted exception's trace is where it was made. */
internal actual fun Throwable.copyStackTraceTo(target: Throwable) = Unit
