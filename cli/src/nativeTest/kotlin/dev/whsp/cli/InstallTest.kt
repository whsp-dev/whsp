package dev.whsp.cli

import kotlin.test.Test
import kotlin.test.assertEquals

/** How an outdated whsp says to update itself, found from how it was installed. */
class InstallTest {
    private class Files(
        override val executable: String? = "/usr/local/bin/whsp",
        private val present: Set<String> = emptySet(),
        private val pacman: List<String> = emptyList(),
        private val osRelease: String? = null,
    ) : InstallFiles {
        override fun exists(path: String) = path in present

        override fun list(directory: String) = if (directory == "/var/lib/pacman/local") pacman else emptyList()

        override fun read(path: String) = osRelease.takeIf { path == "/etc/os-release" }
    }

    @Test
    fun `a whsp under a homebrew cellar is updated with brew`() {
        val brewed = Files(executable = "/opt/homebrew/Cellar/whsp/1.2.1/bin/whsp")
        assertEquals("update it with 'brew upgrade whsp'", upgradeAdvice(brewed))
        val linuxbrew = Files(executable = "/home/linuxbrew/.linuxbrew/Cellar/whsp/1.2.1/bin/whsp")
        assertEquals("update it with 'brew upgrade whsp'", upgradeAdvice(linuxbrew))
    }

    @Test
    fun `each aur package names itself`() {
        val bin = Files(executable = "/usr/bin/whsp", pacman = listOf("glibc-2.40-1", "whsp-cli-bin-1.2.1-1"))
        assertEquals("update it with 'yay -Syu whsp-cli-bin' or your AUR helper", upgradeAdvice(bin))
        val source = Files(executable = "/usr/bin/whsp", pacman = listOf("whsp-cli-1.2.1-1"))
        assertEquals("update it with 'yay -Syu whsp-cli' or your AUR helper", upgradeAdvice(source))
    }

    @Test
    fun `a debian package is upgraded with apt`() {
        val deb = Files(executable = "/usr/bin/whsp", present = setOf("/var/lib/dpkg/info/whsp-cli.list"))
        assertEquals("update it with 'sudo apt update && sudo apt install --only-upgrade whsp-cli'", upgradeAdvice(deb))
    }

    @Test
    fun `fedora and what is like rhel upgrade with dnf`() {
        val fedora = Files(executable = "/usr/bin/whsp", osRelease = "NAME=\"Fedora Linux\"\nID=fedora\nVERSION_ID=41\n")
        assertEquals("update it with 'sudo dnf upgrade whsp-cli'", upgradeAdvice(fedora))
        val rocky = Files(executable = "/usr/bin/whsp", osRelease = "ID=\"rocky\"\nID_LIKE=\"rhel centos fedora\"\n")
        assertEquals("update it with 'sudo dnf upgrade whsp-cli'", upgradeAdvice(rocky))
    }

    @Test
    fun `anything else is sent to the update page`() {
        val download = "download it from https://whsp.dev/update"
        assertEquals(download, upgradeAdvice(Files()))
        assertEquals(download, upgradeAdvice(Files(executable = null)))
        assertEquals(download, upgradeAdvice(Files(executable = "/usr/bin/whsp", osRelease = "ID=ubuntu\nID_LIKE=debian\n")))
        assertEquals(download, upgradeAdvice(Files(executable = "/home/someone/bin/whsp", osRelease = "ID=fedora\n")))
    }

    @Test
    fun `the line names this version the server and what it needs`() {
        assertEquals(
            "this whsp ($VERSION) is too old for https://whsp.dev, which needs 9.0.0 or later: update it with 'brew upgrade whsp'",
            tooOld("https://whsp.dev", "which needs 9.0.0 or later", "update it with 'brew upgrade whsp'"),
        )
        assertEquals("this whsp ($VERSION) is too old for https://whsp.dev: x", tooOld("https://whsp.dev", null, "x"))
    }

    @Test
    fun `this machine's own binary is found`() {
        val path = SystemInstallFiles.executable
        assertEquals(true, path?.startsWith("/"), "$path")
        assertEquals(true, path?.let { SystemInstallFiles.exists(it) }, "$path")
    }
}
