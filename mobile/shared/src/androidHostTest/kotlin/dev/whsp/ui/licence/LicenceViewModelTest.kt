package dev.whsp.ui.licence

import dev.whsp.data.Licence
import dev.whsp.data.Licences
import dev.whsp.data.OWN_LICENCE
import dev.whsp.ui.MainDispatcherRule
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LicenceViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val licences = Licences({ LIST }) { name -> FILES.getValue(name) }

    private fun state(id: String) = LicenceViewModel(id, licences, Dispatchers.Unconfined).uiState.value

    @Test
    fun `an mit library shows its own notice under its licence's name`() {
        val state = state("org.slf4j:slf4j-api")
        assertEquals("SLF4J API Module", state.library?.name)
        assertEquals(listOf(LicenceText("MIT", "Copyright (c) 2004 QOS.ch\n\nPermission is hereby granted.")), state.texts)
        assertEquals(emptyList(), state.linked)
    }

    @Test
    fun `an apache library with a notice shows the notice and then the licence`() {
        val state = state("org.jetbrains.kotlin:kotlin-stdlib")
        assertEquals(listOf(LicenceText(null, "Kotlin Compiler"), LicenceText("Apache License 2.0", "Apache License Version 2.0")), state.texts)
    }

    @Test
    fun `a licence the app has no text of is linked`() {
        val state = state("com.google.android.gms:play-services-base")
        assertEquals(emptyList(), state.texts)
        assertEquals(listOf(Licence("Android Software Development Kit License", "https://developer.android.com/studio/terms.html")), state.linked)
    }

    @Test
    fun `whsp's own licence shows its text under the licence's name`() {
        val state = state(OWN_LICENCE)
        assertEquals("whsp", state.library?.name)
        assertEquals(listOf(LicenceText("PolyForm Strict License 1.0.0", "# Additional Permissions\n\nThe licensor grants you these.")), state.texts)
        assertEquals(emptyList(), state.linked)
    }

    @Test
    fun `a library that is no longer listed says its licence could not be read`() {
        val state = state("com.example:gone")
        assertTrue(state.failed)
        assertNull(state.texts)
    }

    private companion object {
        val LIST =
            """
            {
              "libraries": [
                {"uniqueId": "org.slf4j:slf4j-api", "name": "SLF4J API Module", "artifactVersion": "2.0.20", "licenses": ["MIT"]},
                {"uniqueId": "org.jetbrains.kotlin:kotlin-stdlib", "artifactVersion": "2.3.0", "licenses": ["Apache-2.0"]},
                {"uniqueId": "com.google.android.gms:play-services-base", "artifactVersion": "18.9.0", "licenses": ["ASDKL"]}
              ],
              "licenses": {
                "Apache-2.0": {"name": "Apache License 2.0"},
                "MIT": {"name": "MIT"},
                "ASDKL": {"name": "Android Software Development Kit License", "url": "https://developer.android.com/studio/terms.html"}
              }
            }
            """.trimIndent()

        val FILES =
            mapOf(
                "index.json" to
                    """
                    {
                      "own": {"name": "whsp", "licences": ["PolyForm Strict License 1.0.0"], "notice": "whsp-LICENSE.txt"},
                      "texts": {"Apache-2.0": "Apache-2.0.txt"},
                      "linked": ["ASDKL"],
                      "notices": {"org.slf4j:slf4j-api": "slf4j-LICENSE.txt", "org.jetbrains.kotlin:kotlin-stdlib": "kotlin-NOTICE.txt"}
                    }
                    """.trimIndent(),
                "slf4j-LICENSE.txt" to "Copyright (c) 2004 QOS.ch\n\nPermission is hereby\ngranted.\n",
                "kotlin-NOTICE.txt" to "Kotlin Compiler\n",
                "Apache-2.0.txt" to "   Apache License\n   Version 2.0\n",
                "whsp-LICENSE.txt" to "# Additional Permissions\n\nThe licensor grants\nyou these.\n",
            )
    }
}
