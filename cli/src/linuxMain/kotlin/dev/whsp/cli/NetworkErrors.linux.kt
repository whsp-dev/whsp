package dev.whsp.cli

internal actual fun networkReason(e: Throwable): String? = e.message
