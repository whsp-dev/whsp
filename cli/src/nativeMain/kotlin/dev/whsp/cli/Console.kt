package dev.whsp.cli

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.posix.STDIN_FILENO
import platform.posix.fflush
import platform.posix.fputs
import platform.posix.isatty
import platform.posix.read
import platform.posix.stderr
import platform.posix.stdout

/** Where the CLI writes: [out] for results (what a script reads), [err] for errors and notes. Each line is flushed. */
interface Console {
    fun out(line: String)

    fun err(line: String)
}

/** Standard input, read only when a message isn't given as an argument. */
interface Input {
    /** True when stdin is a terminal: nothing was piped in, and waiting on it would just hang. */
    val isTerminal: Boolean

    fun readAll(): String

    /** One line without its line break, or null at the end of the input. */
    fun readLine(): String?
}

object StdConsole : Console {
    override fun out(line: String) {
        fputs(line + "\n", stdout)
        fflush(stdout)
    }

    override fun err(line: String) {
        fputs(line + "\n", stderr)
        fflush(stderr)
    }
}

object StdInput : Input {
    private const val CHUNK = 8192

    override val isTerminal: Boolean get() = isatty(STDIN_FILENO) == 1

    override fun readAll(): String {
        var data = ByteArray(0)
        val buffer = ByteArray(CHUNK)
        while (true) {
            val n = buffer.usePinned { read(STDIN_FILENO, it.addressOf(0), CHUNK.convert()) }.toInt()
            if (n <= 0) break
            data += buffer.copyOf(n)
        }
        return data.decodeToString()
    }

    override fun readLine(): String? {
        var line = ByteArray(0)
        val byte = ByteArray(1)
        while (line.size < MAX_LINE) {
            val n = byte.usePinned { read(STDIN_FILENO, it.addressOf(0), 1.convert()) }.toInt()
            if (n <= 0) return if (line.isEmpty()) null else line.decodeToString()
            if (byte[0] == NEWLINE) break
            line += byte
        }
        return line.decodeToString().trimEnd('\r')
    }

    private const val MAX_LINE = 1024
    private const val NEWLINE = '\n'.code.toByte()
}

/** [text] as one shell word, whatever it holds. */
internal fun shellQuoted(text: String): String = "'" + text.replace("'", "'\\''") + "'"
