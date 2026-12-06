package dev.whsp.ui.about

import dev.whsp.client.ServerUrl
import dev.whsp.data.AppConfig
import dev.whsp.data.Licence
import dev.whsp.data.Licences
import dev.whsp.ui.MainDispatcherRule
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AboutViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val config = AppConfig(ServerUrl.parse("https://whsp.example.com"), "0.1.0", "abc123")

    @Test
    fun `about lists the libraries the build wrote and what the app carries by name`() {
        val state = AboutViewModel(config, Licences({ LICENCES }) { INDEX }, Dispatchers.Unconfined).uiState.value
        assertEquals("0.1.0", state.version)
        assertEquals("abc123", state.buildId)
        val libraries = checkNotNull(state.libraries)
        assertEquals(listOf("Activity", "Inter", "okhttp", "org.jetbrains.kotlinx:kotlinx-coroutines-core"), libraries.map { it.name })
        val apache = Licence("The Apache License, Version 2.0", "https://www.apache.org/licenses/LICENSE-2.0.txt", "Apache-2.0.txt")
        assertEquals(listOf(apache), libraries[0].licences)
        assertEquals(listOf(Licence("Unlisted-1.0")), libraries[2].licences)
    }

    @Test
    fun `a list that cannot be read leaves the rest of about showing`() {
        val state = AboutViewModel(config, Licences({ "not json" }) { INDEX }, Dispatchers.Unconfined).uiState.value
        assertTrue(state.failed)
        assertNull(state.libraries)
        assertEquals("0.1.0", state.version)
    }

    private companion object {
        // AboutLibraries' format, as mobile/androidApp's build writes it, cut down: a library with no name shows its id.
        val LICENCES =
            """
            {
              "libraries": [
                {"uniqueId": "org.jetbrains.kotlinx:kotlinx-coroutines-core", "artifactVersion": "1.11.0", "licenses": ["Apache-2.0"]},
                {"uniqueId": "com.squareup.okhttp3:okhttp", "name": "okhttp", "artifactVersion": "5.0.0", "licenses": ["Unlisted-1.0"]},
                {"uniqueId": "androidx.activity:activity", "name": "Activity", "artifactVersion": "1.13.0", "licenses": ["Apache-2.0"]}
              ],
              "licenses": {
                "Apache-2.0": {"name": "The Apache License, Version 2.0", "url": "https://www.apache.org/licenses/LICENSE-2.0.txt"}
              }
            }
            """.trimIndent()

        // files/licences/index.json, cut down: Apache-2.0's shared text and a font the app carries.
        val INDEX =
            """
            {
              "texts": {"Apache-2.0": "Apache-2.0.txt"},
              "bundled": [{"id": "inter", "name": "Inter", "licences": ["SIL Open Font License 1.1"], "notice": "inter-OFL.txt"}]
            }
            """.trimIndent()
    }
}
