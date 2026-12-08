package dev.whsp.cli

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import platform.Foundation.NSBundle
import platform.posix.PATH_MAX
import platform.posix.realpath

internal actual fun executablePath(): String? = memScoped {
    // The path it was started by, which for Homebrew's is a link in its bin folder: the Cellar is where that link leads.
    val path = NSBundle.mainBundle.executablePath ?: return null
    val resolved = allocArray<ByteVar>(PATH_MAX)
    realpath(path, resolved)?.toKString()
}
