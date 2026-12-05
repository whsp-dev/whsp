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
        assertTrue(run.err.joinToString("\n").contains("whsp keygen"))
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
    fun `an unknown command or option exits two with a pointer to help`() = runTest {
        val command = runCli(offline, "publish")
        assertEquals(ExitCode.USAGE, command.code)
        assertEquals(listOf("whsp: unknown command 'publish'", "Run 'whsp --help' for the commands."), command.err)

        val option = runCli(offline, "sub", "--follow")
        assertEquals(ExitCode.USAGE, option.code)
        assertEquals(listOf("whsp: unknown option --follow", "Run 'whsp sub --help' for its options."), option.err)
    }

    @Test
    fun `keygen prints an env file of a working key pair`() = runTest {
        val run = runCli(offline, "keygen")
        assertEquals(ExitCode.OK, run.code)
        val vars = run.out.filter { !it.startsWith("#") }.associate { it.substringBefore('=') to it.substringAfter('=') }
        val pub = vars.getValue(ENV_PUB_KEY)
        val sec = vars.getValue(ENV_SEC_KEY)
        val topicId = WhspCrypto.deriveTopicIdFromPublic(pub)
        assertEquals(topicId, WhspCrypto.deriveTopicIdFromSecret(sec))
        assertEquals("# whsp topic $topicId", run.out.first())
        assertTrue(run.err.any { it.contains("secret") })
    }

    @Test
    fun `keygen takes no arguments`() = runTest {
        assertEquals(ExitCode.USAGE, runCli(offline, "keygen", "alerts").code)
    }
}
