package dev.whsp.cli

import dev.whsp.client.ServerUrl
import dev.whsp.core.WhspAccountCrypto
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import platform.posix.EEXIST
import platform.posix.EINTR
import platform.posix.ENOENT
import platform.posix.O_CLOEXEC
import platform.posix.O_CREAT
import platform.posix.O_EXCL
import platform.posix.O_RDONLY
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.errno
import platform.posix.fchmod
import platform.posix.fstat
import platform.posix.fsync
import platform.posix.getpid
import platform.posix.getuid
import platform.posix.mkdir
import platform.posix.open
import platform.posix.read
import platform.posix.rename
import platform.posix.stat
import platform.posix.strerror
import platform.posix.unlink
import platform.posix.write

/**
 * What `whsp login` keeps: the server, the account, this device's token and the `vault_data_key` that opens the whole vault. The key
 * and the token never reach output, logs or error messages; [toString] leaves them out.
 */
@Serializable
class Session(
    val server: String,
    @SerialName("account_id") val accountId: String,
    val email: String,
    @SerialName("device_name") val deviceName: String,
    val token: String,
    @SerialName("vault_data_key") val vaultDataKey: String,
) {
    val serverUrl: ServerUrl get() = parseServer(server)

    fun vaultKey(): ByteArray = WhspAccountCrypto.decodeKeyBase64Url(vaultDataKey)

    override fun toString() = "Session($email on $server)"
}

/** Something the CLI can't do for a reason it states: the CLI prints [message] and exits with [ExitCode.REFUSED]. */
class CommandFailure(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * `session.json` in the config directory: `$XDG_CONFIG_HOME/whsp`, else `~/.config/whsp`. The directory is made `0700` and the file
 * written `0600` through a temporary file renamed over it, so a crash never leaves half a session. Like ssh with a private key,
 * [read] refuses a file that anyone else can read or that another user owns.
 */
class SessionFile(private val dir: String) {
    val path = "$dir/$FILE_NAME"

    /** The session, or null when there is none. [strict] false skips the ownership checks, for `logout` to revoke a leaked token. */
    fun read(strict: Boolean = true): Session? {
        val bytes = readBytes(strict) ?: return null
        return try {
            cliJson.decodeFromString<Session>(bytes.decodeToString()).also { it.vaultKey() }
        } catch (_: SerializationException) {
            throw CommandFailure("$path isn't a whsp session: run 'whsp login --force' to sign in again")
        } catch (_: IllegalArgumentException) {
            throw CommandFailure("$path isn't a whsp session: run 'whsp login --force' to sign in again")
        }
    }

    fun write(session: Session) {
        makeDirs()
        val temp = "$path.tmp-${getpid()}"
        unlink(temp)
        val fd = open(temp, O_WRONLY or O_CREAT or O_EXCL or O_CLOEXEC, FILE_MODE)
        if (fd < 0) throw failure("can't write", temp)
        try {
            fchmod(fd, FILE_MODE.convert())
            writeAll(fd, cliJson.encodeToString(session).encodeToByteArray(), temp)
            if (fsync(fd) != 0) throw failure("can't write", temp)
        } catch (e: CommandFailure) {
            close(fd)
            unlink(temp)
            throw e
        }
        close(fd)
        if (rename(temp, path) != 0) {
            val e = failure("can't write", path)
            unlink(temp)
            throw e
        }
    }

    /** True when there was a file to delete. */
    fun delete(): Boolean {
        if (unlink(path) == 0) return true
        if (errno == ENOENT) return false
        throw failure("can't delete", path)
    }

    private fun readBytes(strict: Boolean): ByteArray? = memScoped {
        val fd = open(path, O_RDONLY or O_CLOEXEC)
        if (fd < 0) {
            if (errno == ENOENT) return null
            throw failure("can't read", path)
        }
        try {
            val info = alloc<stat>()
            if (fstat(fd, info.ptr) != 0) throw failure("can't read", path)
            val mode = info.st_mode.convert<Int>() and PERMISSION_BITS
            if (strict && info.st_uid != getuid()) {
                throw CommandFailure("$path belongs to another user: it isn't yours to use. Run 'whsp login --force' to sign in again")
            }
            if (strict && mode and GROUP_AND_OTHER_BITS != 0) {
                throw CommandFailure(
                    "$path can be read by other users (mode ${mode.toString(OCTAL)}), and it holds the key to your vault. " +
                        "Run 'chmod 600 $path' if no one else has read it, or 'whsp logout' to revoke it",
                )
            }
            readAll(fd)
        } finally {
            close(fd)
        }
    }

    private fun readAll(fd: Int): ByteArray {
        var data = ByteArray(0)
        val buffer = ByteArray(CHUNK)
        while (true) {
            val n = buffer.usePinned { read(fd, it.addressOf(0), CHUNK.convert()) }.toInt()
            if (n < 0 && errno == EINTR) continue
            if (n < 0) throw failure("can't read", path)
            if (n == 0) return data
            if (data.size + n > MAX_SESSION_BYTES) throw CommandFailure("$path is too large to be a whsp session")
            data += buffer.copyOf(n)
        }
    }

    private fun writeAll(fd: Int, bytes: ByteArray, name: String) {
        var offset = 0
        while (offset < bytes.size) {
            val n = bytes.usePinned { write(fd, it.addressOf(offset), (bytes.size - offset).convert()) }.toInt()
            if (n < 0 && errno == EINTR) continue
            if (n <= 0) throw failure("can't write", name)
            offset += n
        }
    }

    /** Makes [dir] and any missing parent, each `0700`. */
    private fun makeDirs() {
        val parts = dir.split('/')
        for (i in 1..parts.size) {
            val prefix = parts.take(i).joinToString("/")
            if (prefix.isEmpty()) continue
            if (mkdir(prefix, DIR_MODE.convert()) != 0 && errno != EEXIST) throw failure("can't make", prefix)
        }
    }

    private fun failure(what: String, name: String) = CommandFailure("$what $name: ${strerror(errno)?.toKString() ?: "error $errno"}")

    companion object {
        const val FILE_NAME = "session.json"
        private const val OCTAL = 8
        private val FILE_MODE = "600".toInt(OCTAL)
        private val DIR_MODE = "700".toInt(OCTAL)
        private val PERMISSION_BITS = "777".toInt(OCTAL)
        private val GROUP_AND_OTHER_BITS = "077".toInt(OCTAL)
        private const val CHUNK = 4096

        /** A session is a few hundred bytes; anything far larger isn't one. */
        private const val MAX_SESSION_BYTES = 64 * 1024

        /** `$XDG_CONFIG_HOME/whsp` when that is an absolute path (the XDG spec ignores a relative one), else `$HOME/.config/whsp`. */
        fun locate(env: (String) -> String?): SessionFile {
            env("XDG_CONFIG_HOME")?.takeIf { it.startsWith("/") }?.let { return SessionFile(it.trimEnd('/') + "/whsp") }
            val home = env("HOME")?.takeIf { it.startsWith("/") }
                ?: throw CommandFailure("HOME isn't set, so there's nowhere to keep the session: set HOME or XDG_CONFIG_HOME")
            return SessionFile(home.trimEnd('/') + "/.config/whsp")
        }
    }
}
