package dev.whsp.ui.components.field

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.whsp.ui.components.platform.RefreshesPaste
import dev.whsp.ui.components.platform.textInputImeOptions
import dev.whsp.ui.theme.WhspTheme

/**
 * A text field with its submit at the end of the well (the web's `flex gap-2` row of an `Input` and a `Button`, as the recovery
 * key's check): the label over both, the well taking what the [button] leaves, the two 36 dp tall. For a form of one short
 * answer; a form of several fields keeps its button under them.
 */
@Composable
fun TextFieldWithButton(
    state: TextFieldState,
    label: String,
    button: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
) {
    val colors = WhspTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Labelled(label, enabled = true, modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two), verticalAlignment = Alignment.CenterVertically) {
            RefreshesPaste { refresh ->
                BasicTextField(
                    state = state,
                    textStyle = WhspTheme.type.small.copy(color = colors.fgPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = keyboardOptions.copy(platformImeOptions = keyboardOptions.platformImeOptions ?: textInputImeOptions()),
                    onKeyboardAction = closesKeyboard(onKeyboardAction, keyboardOptions.imeAction),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    interactionSource = interaction,
                    modifier = refresh.weight(1f).well(focused, isError).semantics { contentDescription = label },
                    decorator = { inner -> FieldBox(placeholder = null, empty = state.text.isEmpty(), inner) },
                )
            }
            button()
        }
    }
}
