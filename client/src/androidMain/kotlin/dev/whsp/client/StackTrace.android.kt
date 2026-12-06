package dev.whsp.client

internal actual fun Throwable.copyStackTraceTo(target: Throwable) {
    target.stackTrace = stackTrace
}
