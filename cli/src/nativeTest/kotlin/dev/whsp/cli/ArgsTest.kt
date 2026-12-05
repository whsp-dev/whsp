package dev.whsp.cli

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArgsTest {
    private fun parse(vararg args: String) = Args.parse(args.toList(), options = setOf("title", "tag"), flags = setOf("json"))

    @Test
    fun `options flags and positionals are told apart in any order`() {
        val args = parse("hello", "--title", "Deploy", "--json", "--tag=ci", "--tag", "prod")
        assertEquals("Deploy", args.single("title"))
        assertEquals(listOf("ci", "prod"), args.all("tag"))
        assertTrue(args.has("json"))
        assertEquals(listOf("hello"), args.positionals)
    }

    @Test
    fun `an option not given reads as null and a flag as unset`() {
        val args = parse()
        assertNull(args.single("title"))
        assertEquals(emptyList(), args.all("tag"))
        assertFalse(args.has("json"))
    }

    @Test
    fun `everything after a double dash and a lone dash are positionals`() {
        assertEquals(listOf("-", "--json", "-5"), parse("-", "--", "--json", "-5").positionals)
    }

    @Test
    fun `a topic id that starts with a dash is a positional`() {
        val single = "-I8IstfRkld8LIuw5SXrFw"
        val double = "--8IstfRkld8LIuw5SXrFw"
        assertEquals(listOf(single, "hi", double), parse(single, "hi", double).positionals)
        assertEquals("unknown option -x", assertFailsWith<UsageException> { parse("-x") }.message)
    }

    @Test
    fun `an equals sign inside a value is kept`() {
        assertEquals("a=b", parse("--title=a=b").single("title"))
    }

    @Test
    fun `an unknown option is a usage error`() {
        assertEquals("unknown option --nope", assertFailsWith<UsageException> { parse("--nope") }.message)
        assertEquals("unknown option -x", assertFailsWith<UsageException> { parse("-x") }.message)
    }

    @Test
    fun `an option without its value is a usage error`() {
        assertEquals("--title needs a value", assertFailsWith<UsageException> { parse("--title") }.message)
    }

    @Test
    fun `a flag given a value is a usage error`() {
        assertEquals("--json takes no value", assertFailsWith<UsageException> { parse("--json=yes") }.message)
    }

    @Test
    fun `a single option given twice is a usage error`() {
        val args = parse("--title", "a", "--title", "b")
        assertEquals("--title is given more than once", assertFailsWith<UsageException> { args.single("title") }.message)
    }
}
