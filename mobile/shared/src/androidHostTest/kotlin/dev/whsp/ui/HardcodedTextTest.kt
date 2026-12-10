package dev.whsp.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Every word the app shows or says comes from composeResources/values/strings.xml, so a translation is a new strings.xml and no
 * code. This reads the app's Kotlin and fails on any string literal with a letter in it, apart from the few below that a person
 * never reads. Generated files (the tokens, the icons) are skipped, and so are [untranslated] files.
 */
class HardcodedTextTest {
    @Test
    fun `every word a person reads comes from the string resources`() {
        val found =
            roots.flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" } }
                .filterNot { it.readText().startsWith("// Generated") || it.name in untranslated }
                .flatMap { file -> literals(file.readText()).filter(::isText).map { "${file.name}: \"$it\"" } }
        assertEquals(emptyList(), found, "Text in Kotlin: put it in composeResources/values/strings.xml and use stringResource")
    }

    private companion object {
        // The app's source sets, tests apart, from the shared module's folder (where Gradle runs its tests).
        val roots =
            listOf(File("src"), File("../androidApp/src"), File("../push/src"))
                .flatMap { it.listFiles().orEmpty().toList() }
                .filter { it.isDirectory && !it.name.contains("Test") }

        // Files of words that stay as their owner has them, in every language, each for a reason: the web shows the same with
        // `translate="no"`.
        val untranslated =
            setOf(
                // Each service's name, its template's name on the URL, and the words of its own screens and settings that its
                // setup steps name (`Settings → Webhooks`): the service shows them in English whatever the phone's language.
                "Services.kt",
            )

        // Literals a person never reads, each for a reason.
        val allowed =
            setOf(
                // Animation labels, for Compose's tooling only.
                "spinner",
                "turn",
                "cursor",
                "blink",
                "live",
                "ping",
                "pulse",
                // The cursor's inline-content id in an AnnotatedString.
                "whsp.cursor",
                // OpenType features: no ligatures in keys and code.
                "liga 0, calt 0",
                // The schemes a link may have to be opened.
                "http",
                "https",
                // A string resource's name prefix, dropped to name a screenshot file.
                "catalogue_",
                // A key in a ViewModel's saved state.
                "themes",
                // A programmer's mistake, never shown.
                "WhspTheme.type is read outside WhspTheme",
            )

        // Annotations take literals that are names for the compiler, detekt and the wire, not text.
        val annotation = Regex("""@(?:file:)?(?:Suppress|SuppressLint|OptIn|SerialName)\([^)]*\)""")

        // A `const val` is a name for a machine: a wire field, a storage key, a cipher. Words a person reads come from resources,
        // which can't be constants, so a constant is never one of them.
        val constant = Regex("""const val \w+(?:: String)? = "(?:[^"\\]|\\.)*"""")

        // A list in a constant's name (`val COMMON = listOf("password", …)`) is data the code matches against, for the same reason.
        val constantList = Regex("""val [A-Z][A-Z0-9_]* = listOf\((?:[^()]|\([^)]*\))*\)""")

        // A log line's text is for whoever reads Logcat, never shown (docs/MOBILE.md, Logging): `log.w(e) { "…" }`.
        val logLine = Regex("""\b\w*[lL]og\.(?:[vdiwea]|logBlock)\b(?:\([^()]*\))?\s*\{\s*"(?:[^"\\]|\\.)*"\s*}""")
        val template = Regex("""\$\{[^}]*}|\$[A-Za-z_]\w*""")
        val escape = Regex("""\\u[0-9A-Fa-f]{4}|\\.""")

        fun isText(literal: String): Boolean = literal !in allowed && literal.replace(template, "").replace(escape, "").any { it.isLetter() }

        /** The string literals in [source], outside comments, with their escapes left as written. */
        fun literals(source: String): List<String> {
            val code = source.replace(annotation, "").replace(constant, "").replace(constantList, "").replace(logLine, "")
            val found = mutableListOf<String>()
            var i = 0
            while (i < code.length) {
                when {
                    code.startsWith("//", i) -> i = code.indexOf('\n', i).let { if (it < 0) code.length else it }
                    code.startsWith("/*", i) -> i = code.indexOf("*/", i + 2).let { if (it < 0) code.length else it + 2 }
                    code.startsWith("\"\"\"", i) -> {
                        val end = code.indexOf("\"\"\"", i + 3).let { if (it < 0) code.length else it }
                        found += code.substring(i + 3, end)
                        i = end + 3
                    }
                    code[i] == '\'' -> i = skipQuoted(code, i, '\'')
                    code[i] == '"' -> {
                        val end = skipQuoted(code, i, '"')
                        found += code.substring(i + 1, end - 1)
                        i = end
                    }
                    else -> i++
                }
            }
            return found
        }

        /** The index just past the quote that closes the one at [start]. */
        fun skipQuoted(code: String, start: Int, quote: Char): Int {
            var i = start + 1
            while (i < code.length && code[i] != quote) i += if (code[i] == '\\') 2 else 1
            return minOf(i + 1, code.length)
        }
    }
}
