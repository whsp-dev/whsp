package dev.whsp.ui.components.code

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val URL = "https://whsp.test/v1/hook/whsp_hook_abc"
private const val SHOWN = 26

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KeyFieldTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a concealed value is read as its start then the hidden label never as dots`() {
        compose.setContent {
            WhspTheme(ThemeChoice.Light) { KeyField(URL, label = "copy", concealFrom = SHOWN, concealedLabel = "URL hidden", onReveal = {}) }
        }
        compose.onNodeWithContentDescription(URL.take(SHOWN) + ", URL hidden").assertExists()
        compose.onAllNodesWithText("•", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `a revealed value is read whole`() {
        compose.setContent {
            WhspTheme(ThemeChoice.Light) {
                KeyField(URL, label = "copy", concealFrom = SHOWN, revealed = true, concealedLabel = "URL hidden", onReveal = {})
            }
        }
        compose.onNodeWithText(URL).assertExists()
    }
}
