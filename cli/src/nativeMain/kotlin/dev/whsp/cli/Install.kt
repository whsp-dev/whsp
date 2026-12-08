package dev.whsp.cli

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import platform.posix.F_OK
import platform.posix.access
import platform.posix.closedir
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.opendir
import platform.posix.readdir

/** What tells how this whsp was installed: its own path, links resolved, and the files package managers keep. */
internal interface InstallFiles {
    /** This binary's path with its links resolved, or null when it can't be found. */
    val executable: String?

    fun exists(path: String): Boolean

    /** The names in [directory]; none when it can't be read. */
    fun list(directory: String): List<String>

    /** The start of the text file at [path], or null when it can't be read. */
    fun read(path: String): String?
}

/** This binary's own path, links resolved: from the system, as `/proc/self/exe` or `_NSGetExecutablePath` give it. */
internal expect fun executablePath(): String?

/** The files of this machine. */
internal object SystemInstallFiles : InstallFiles {
    override val executable: String? get() = executablePath()

    override fun exists(path: String): Boolean = access(path, F_OK) == 0

    override fun list(directory: String): List<String> {
        val dir = opendir(directory) ?: return emptyList()
        try {
            return generateSequence { readdir(dir) }.map { it.pointed.d_name.toKString() }.toList()
        } finally {
            closedir(dir)
        }
    }

    override fun read(path: String): String? {
        val file = fopen(path, "r") ?: return null
        try {
            return memScoped {
                val buffer = allocArray<ByteVar>(READ_BYTES + 1)
                val count = fread(buffer, 1u, READ_BYTES.convert(), file).toInt()
                buffer[count] = 0
                buffer.toKString()
            }
        } finally {
            fclose(file)
        }
    }

    /** `/etc/os-release` is a few hundred bytes. */
    private const val READ_BYTES = 8192
}

private const val PACMAN_LOCAL = "/var/lib/pacman/local"
private const val DPKG_LIST = "/var/lib/dpkg/info/whsp-cli.list"
private const val OS_RELEASE = "/etc/os-release"

/** `whsp-cli-1.2.1-1`, pacman's folder for the AUR package built from source (`whsp-cli-bin-...` is the other one). */
private val AUR_SOURCE = Regex("whsp-cli-[0-9].*")

/**
 * How to update this whsp, found from how it was installed (Homebrew, the AUR, apt, dnf), with no command run and nothing sent; an
 * archive or a build from source is sent to the page that says how.
 */
internal fun upgradeAdvice(files: InstallFiles): String {
    val executable = files.executable
    val pacman = files.list(PACMAN_LOCAL)
    val aur = when {
        pacman.any { it.startsWith("whsp-cli-bin-") } -> "whsp-cli-bin"
        pacman.any { AUR_SOURCE.matches(it) } -> "whsp-cli"
        else -> null
    }
    return when {
        executable?.contains("/Cellar/whsp/") == true -> "update it with 'brew upgrade whsp'"
        aur != null -> "update it with 'yay -Syu $aur' or your AUR helper"
        files.exists(DPKG_LIST) -> "update it with 'sudo apt update && sudo apt install --only-upgrade whsp-cli'"
        executable == "/usr/bin/whsp" && isFedoraLike(files.read(OS_RELEASE)) -> "update it with 'sudo dnf upgrade whsp-cli'"
        else -> "download it from https://whsp.dev/update"
    }
}

/** Whether `/etc/os-release` names Fedora or RHEL as the system (`ID`) or one it's like (`ID_LIKE`: Rocky, Alma, CentOS). */
private fun isFedoraLike(osRelease: String?): Boolean = osRelease.orEmpty().lines()
    .filter { it.startsWith("ID=") || it.startsWith("ID_LIKE=") }
    .flatMap { it.substringAfter('=').trim('"', '\'').split(' ') }
    .any { it == "fedora" || it == "rhel" }

/**
 * The one line for a whsp too old for [server]: [why] says what it needs (`which needs 1.3.0 or later`), [advice] how to update
 * (`update it with 'brew upgrade whsp'`).
 */
internal fun tooOld(server: String, why: String?, advice: String): String =
    "this whsp ($VERSION) is too old for $server${why?.let { ", $it" }.orEmpty()}: $advice"
