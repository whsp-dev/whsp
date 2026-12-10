package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

/**
 * How many times the clipboard has changed while the app was away, as state: 0 where nothing needs to know (Android, an iPhone).
 */
@Composable
internal expect fun clipboardChanges(): Int

/**
 * A text field in [content] that reads the clipboard afresh when [clipboardChanges] moves, its focus kept. The field takes the
 * modifier it's given, its text stays in its `TextFieldState`.
 *
 * Compose (1.13) reads whether the clipboard holds text when a field appears, and after its own copy and cut; the system menu that
 * native text input shows on a Mac never asks it again. So text copied in another app, with the field already on screen, could
 * not be pasted (⌘V or Paste) there.
 */
@Composable
internal fun RefreshesPaste(content: @Composable (Modifier) -> Unit) {
    val changes = clipboardChanges()
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    // Read before the old field goes, which takes its focus with it.
    val refocus = remember(changes) { focused }
    key(changes) {
        content(Modifier.focusRequester(requester).onFocusChanged { focused = it.isFocused })
        LaunchedEffect(Unit) { if (refocus) requester.requestFocus() }
    }
}
