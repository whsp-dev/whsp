package dev.whsp.ui.components.field

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.platform.RefreshesPaste
import dev.whsp.ui.components.platform.textInputImeOptions
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.theme.WhspTheme

// The web's search input: the icon `size-4` at `left-3`, the text after it (`pl-9`).
private val SearchIcon = 16.dp

/** A search box (the inbox's `message-search`): a text field with the search icon at its start, and [hint] under it. */
@Composable
fun SearchField(state: TextFieldState, label: String, modifier: Modifier = Modifier, hint: String? = null) {
    val colors = WhspTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.oneHalf)) {
        Labelled(label, enabled = true) {
            RefreshesPaste { refresh ->
                BasicTextField(
                    state = state,
                    textStyle = WhspTheme.type.small.copy(color = colors.fgPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Search,
                        platformImeOptions = textInputImeOptions(),
                    ),
                    // Search filters as you type, so the key only puts the keyboard away to show the results.
                    onKeyboardAction = closesKeyboard(handler = null, ImeAction.Search),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    interactionSource = interaction,
                    modifier = refresh.well(focused, isError = false).semantics { contentDescription = label },
                    decorator = { inner ->
                        Row(Modifier.padding(start = WhspTheme.spacing.three), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Lucide.Search, contentDescription = null, tint = colors.fgMuted, modifier = Modifier.size(SearchIcon))
                            Box(Modifier.weight(1f)) { FieldBox(placeholder = null, empty = state.text.isEmpty(), inner) }
                        }
                    },
                )
            }
        }
        if (hint != null) FieldHint(hint)
    }
}
