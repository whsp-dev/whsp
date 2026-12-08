package dev.whsp.cli

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import platform.posix.PATH_MAX
import platform.posix.readlink

// `/proc/self/exe` is a link to the binary, its own links already resolved.
internal actual fun executablePath(): String? = memScoped {
    val path = allocArray<ByteVar>(PATH_MAX + 1)
    val length = readlink("/proc/self/exe", path, PATH_MAX.convert()).toInt()
    if (length <= 0) return null
    path[length] = 0
    path.toKString()
}
