package dev.whsp.client

import kotlin.test.Test
import kotlin.test.assertEquals

class ErrorCodeTest {
    @Test
    fun `the client knows every code of the protocol's errors table with its status`() {
        val table = projectFile("docs/PROTOCOL.md").substringAfter("\n### Errors\n").substringBefore("\n#")
        val documented = Regex("""^\| (\d{3}) \| `([^`]+)` \|""", RegexOption.MULTILINE).findAll(table)
            .associate { it.groupValues[2] to it.groupValues[1].toInt() }
        assertEquals(documented, ErrorCode.STATUS)
    }
}
