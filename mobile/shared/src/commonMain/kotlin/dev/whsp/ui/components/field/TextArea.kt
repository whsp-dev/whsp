package dev.whsp.ui.components.field

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.whsp.ui.components.platform.RefreshesPaste
import dev.whsp.ui.components.platform.textInputImeOptions
import dev.whsp.ui.theme.WhspTheme

// The web's message field: at least 80 px (min-h-20), 8 px above and below (py-2), up to a few lines before it scrolls.
private val AreaMinHeight = 80.dp
private const val MAX_LINES = 6

/**
 * A labelled field for a few lines of prose (the web's `textarea`, as the send form has it): the text field's well, taller, in
 * the sans face at the relaxed leading. Return starts a new line.
 */
@Composable
fun TextArea(state: TextFieldState, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, isError: Boolean = false) {
    val colors = WhspTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Labelled(label, enabled, modifier = modifier) {
        RefreshesPaste { refresh ->
            BasicTextField(
                state = state,
                enabled = enabled,
                textStyle = WhspTheme.type.prose.copy(color = colors.fgPrimary),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(platformImeOptions = textInputImeOptions()),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = MAX_LINES),
                interactionSource = interaction,
                modifier = refresh.well(focused, isError, minHeight = AreaMinHeight).semantics { contentDescription = label },
                decorator = { inner ->
                    Box(Modifier.fillMaxWidth().padding(horizontal = WhspTheme.spacing.three, vertical = WhspTheme.spacing.two)) { inner() }
                },
            )
        }
    }
}
