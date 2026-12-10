package dev.whsp.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The app and the web are one product (design/PARITY.md): every component the app has its row in design/LANGUAGE.md's Components
 * table, saying what the web has instead (or "None" and why), and every screen its row in PARITY.md's Screens table. The web's
 * `twins.test.ts` checks its side the same way. Neither can tell whether two twins look alike: that's PARITY.md's steps.
 */
class TwinsTest {
    @Test
    fun `every component the app has is in the components table`() {
        val named = componentRows().flatMap { named(it.getOrElse(2) { "" }) }
        val missing = components().filterNot { it in named }
        assertEquals(emptyList(), missing, "Add each to design/LANGUAGE.md, Components, with its web twin or None and why")
    }

    @Test
    fun `the components table names no app file that is gone`() {
        val gone = componentRows().flatMap { named(it.getOrElse(2) { "" }) }
            .filter { it.endsWith(".kt") }
            .filterNot { File(COMPONENTS, it).isFile || File(UI, it).isFile }
        assertEquals(emptyList(), gone, "Rename or remove these in design/LANGUAGE.md, Components")
    }

    @Test
    fun `every row of the components table says what each side has`() {
        val empty = componentRows().filter { it.size < 4 || it[1].isEmpty() || it[2].isEmpty() }.map { it.first() }
        assertEquals(emptyList(), empty, "Each row says what the web and the app have, or None")
    }

    @Test
    fun `every screen the app has is in the screens table`() {
        val named = table("PARITY.md", "| Web (`web/src/routes/app/`)").flatMap { named(it.getOrElse(1) { "" }) }
        val screens = UI.listFiles().orEmpty().filter { it.isDirectory && it.name !in NOT_SCREENS }.map { "${it.name}/" }
        assertEquals(emptyList(), screens.filterNot { it in named }, "Add each to design/PARITY.md, Screens, with what the web has")
        assertEquals(emptyList(), named.filterNot { File(UI, it).isDirectory }, "Rename or remove these in design/PARITY.md, Screens")
    }

    private companion object {
        // From the shared module's folder, where Gradle runs its tests.
        val UI = File("src/commonMain/kotlin/dev/whsp/ui")
        val COMPONENTS = File(UI, "components")
        val DESIGN = File("../../design")

        // Folders under ui/ that aren't screens: the components, the app's frame and navigation, shared helpers, the generated icons,
        // the theme, and the debug build's catalogue.
        val NOT_SCREENS = setOf("components", "app", "common", "icons", "theme", "catalogue")

        // Modifiers draw parts of other components (a frame, a ring, a dashed line); they're named where those are.
        const val NOT_COMPONENTS = "modifier"

        /**
         * The components, as the table names them (`group/Name.kt`): each file that holds a public composable of its own name. An
         * enum of sizes or a platform helper is part of a component, not one.
         */
        fun components(): List<String> = COMPONENTS.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.parentFile?.name != NOT_COMPONENTS }
            .filter { file -> Regex("""(?m)^@Composable\s+fun\s+${file.nameWithoutExtension}\s*\(""").containsMatchIn(file.readText()) }
            .map { it.relativeTo(COMPONENTS).invariantSeparatorsPath }
            .sorted()
            .toList()

        fun componentRows(): List<List<String>> = table("LANGUAGE.md", "| Component | Web | Compose")

        /** The rows of the Markdown table in [file] whose header starts with [header], each a list of its cells. */
        fun table(file: String, header: String): List<List<String>> {
            val lines = File(DESIGN, file).readLines()
            val start = lines.indexOfFirst { it.startsWith(header) }
            assertTrue(start >= 0, "$file has a table headed $header")
            return lines.drop(start + 2).takeWhile { it.startsWith("|") }.map { line ->
                line.removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
            }
        }

        /** What a cell names in backticks. */
        fun named(cell: String): List<String> = Regex("`([^`]+)`").findAll(cell).map { it.groupValues[1] }.toList()
    }
}
