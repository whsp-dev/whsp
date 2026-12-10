package dev.whsp.ui.components.field

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import dev.whsp.ui.components.platform.RefreshesPaste
import dev.whsp.ui.components.platform.textInputImeOptions
import dev.whsp.ui.theme.WhspTheme

/**
 * A labelled text field (`ui/input` under `ui/label`): a strong hairline well on the subtle background, its caret and focus in
 * phosphor, its border in danger when [isError].
 */
@Composable
fun TextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    contentType: ContentType? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
) {
    val colors = WhspTheme.colors
    val type = WhspTheme.type
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val options = keyboardOptions.copy(platformImeOptions = keyboardOptions.platformImeOptions ?: textInputImeOptions(contentType))
    Labelled(label, enabled, modifier = modifier) {
        RefreshesPaste { refresh ->
            BasicTextField(
                state = state,
                enabled = enabled,
                textStyle = type.small.copy(color = colors.fgPrimary),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = options,
                onKeyboardAction = closesKeyboard(onKeyboardAction, keyboardOptions.imeAction),
                lineLimits = TextFieldLineLimits.SingleLine,
                interactionSource = interaction,
                modifier =
                refresh.well(focused, isError).semantics {
                    contentDescription = label
                    if (contentType != null) this.contentType = contentType
                },
                decorator = { inner -> FieldBox(placeholder, empty = state.text.isEmpty(), inner) },
            )
        }
    }
}
