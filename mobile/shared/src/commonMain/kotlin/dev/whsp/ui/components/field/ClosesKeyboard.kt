package dev.whsp.ui.components.field

import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction

/**
 * A field's keyboard action: [handler] (or the platform's own when there is none), then, unless the key moves to another field
 * (Next, Previous), the keyboard put away, so what the form did shows rather than staying under it.
 */
@Composable
internal fun closesKeyboard(handler: KeyboardActionHandler?, imeAction: ImeAction): KeyboardActionHandler {
    val focusManager = LocalFocusManager.current
    return KeyboardActionHandler { performDefaultAction ->
        if (handler == null) performDefaultAction() else handler.onKeyboardAction(performDefaultAction)
        if (imeAction != ImeAction.Next && imeAction != ImeAction.Previous) focusManager.clearFocus()
    }
}
