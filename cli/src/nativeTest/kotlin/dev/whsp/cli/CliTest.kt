package dev.whsp.cli

import dev.whsp.core.WhspCrypto
import io.ktor.client.HttpClient
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the CLI prints and the exit code it ends with, for each way a run can go. */
class CliTest {
    // These runs never reach the network.
    private val offline = HttpClient()

    @Test
    fun `no command prints the usage to stderr and exits two`() = runTest {
        val run = runCli(offline)
        assertEquals(ExitCode.USAGE, run.code)
        assertTrue(run.err.joinToString("\n").contains("whsp login"))
    }

    @Test
    fun `help prints to stdout and exits zero`() = runTest {
        for (args in listOf(arrayOf("--help"), arrayOf("help", "sub"), arrayOf("pub", "-h"), arrayOf("sub", "--json", "--help"))) {
            val run = runCli(offline, *args)
            assertEquals(ExitCode.OK, run.code, args.joinToString(" "))
            assertTrue(run.out.isNotEmpty())
        }
        assertTrue(runCli(offline, "sub", "--help").out.joinToString("\n").contains(ENV_SEC_KEY))
        assertTrue(runCli(offline, "pub", "--help").out.joinToString("\n").contains(ENV_PUB_KEY))
    }

    @Test
    fun `version prints the version from gradle properties and exits zero`() = runTest {
        for (args in listOf(arrayOf("--version"), arrayOf("version"))) {
            val run = runCli(offline, *args)
            assertEquals(ExitCode.OK, run.code, args.joinToString(" "))
            assertEquals(listOf("whsp $VERSION"), run.out)
        }
        assertTrue(Regex("""\d+\.\d+\.\d+""").matches(VERSION), VERSION)
    }

    @Test
    fun `an unknown command or option exits two with a pointer to help`() = runTest {
        val command = runCli(offline, "publish")
        assertEquals(ExitCode.USAGE, command.code)
        assertEquals(listOf("whsp: unknown command 'publish'", "Run 'whsp --help' for the commands."), command.err)

        val option = runCli(offline, "sub", "--follow")
        assertEquals(ExitCode.USAGE, option.code)
        assertEquals(listOf("whsp: unknown option --follow", "Run 'whsp sub --help' for its options."), option.err)
    }
}
