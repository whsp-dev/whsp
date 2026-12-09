package dev.whsp.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ListFocusTest {
    @get:Rule
    val compose = createComposeRule()

    private val deletedHere = DeletedHere()
    private val ids = mutableStateOf(listOf("a", "b", "c"))

    // Keyboard input: in touch mode a row isn't a focus stop, as on the phone without a keyboard.
    private fun list() = compose.setContent {
        LocalInputModeManager.current.requestInputMode(InputMode.Keyboard)
        val focus = rememberListFocus(ids.value, deletedHere)
        Column {
            BasicText("Heading", focus.heading())
            ids.value.forEach { id -> BasicText(id, focus.row(id).clickable {}) }
        }
    }

    private fun delete(id: String) {
        ids.value -= id
        deletedHere.deleted(id)
        compose.waitForIdle()
    }

    @Test
    fun `focus goes to the row after a deleted one`() {
        list()
        delete("b")
        compose.onNodeWithText("c").assertIsFocused()
    }

    @Test
    fun `focus goes to the row before when the last one is deleted`() {
        list()
        delete("c")
        compose.onNodeWithText("b").assertIsFocused()
    }

    @Test
    fun `focus goes to the heading when nothing is left`() {
        ids.value = listOf("a")
        list()
        delete("a")
        compose.onNodeWithText("Heading").assertIsFocused()
    }

    @Test
    fun `another list's delete is left for that list to take`() {
        list()
        deletedHere.deleted("a topic")
        compose.waitForIdle()
        compose.onNodeWithText("Heading").assertIsNotFocused()
        assertEquals("a topic", deletedHere.id.value)
    }
}
