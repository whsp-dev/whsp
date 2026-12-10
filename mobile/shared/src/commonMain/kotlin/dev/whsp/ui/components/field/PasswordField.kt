package dev.whsp.ui.components.field

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.keepsKeyboard
import dev.whsp.ui.components.platform.RefreshesPaste
import dev.whsp.ui.components.platform.textInputImeOptions
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.password_hide
import dev.whsp.ui.resources.password_hide_action
import dev.whsp.ui.resources.password_show
import dev.whsp.ui.resources.password_show_action
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * A password field (`PasswordInput.svelte`): hidden until Show is pressed. Show sits beside the label rather than in the field,
 * where password managers put their own icons. compose-unstyled has no secure field, so this one is foundation's
 * [BasicSecureTextField] in the same well.
 */
@Composable
fun PasswordField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    contentType: ContentType = ContentType.Password,
    onKeyboardAction: KeyboardActionHandler? = null,
) {
    var shown by rememberSaveable { mutableStateOf(false) }
    val colors = WhspTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Labelled(
        label = label,
        enabled = enabled,
        modifier = modifier,
        action = {
            // Show works on the field, so pressing it keeps the keyboard up.
            Row(
                modifier =
                Modifier.keepsKeyboard().clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(if (shown) Res.string.password_hide_action else Res.string.password_show_action),
                ) { shown = !shown },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (shown) Lucide.EyeOff else Lucide.Eye, contentDescription = null, modifier = Modifier.size(ShowIcon), tint = colors.fgMuted)
                Text(stringResource(if (shown) Res.string.password_hide else Res.string.password_show), style = WhspTheme.type.caption, color = colors.fgMuted)
            }
        },
    ) {
        RefreshesPaste { refresh ->
            BasicSecureTextField(
                state = state,
                enabled = enabled,
                textStyle = WhspTheme.type.small.copy(color = colors.fgPrimary),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions =
                KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                    platformImeOptions = textInputImeOptions(contentType),
                ),
                onKeyboardAction = closesKeyboard(onKeyboardAction, ImeAction.Default),
                textObfuscationMode = if (shown) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                interactionSource = interaction,
                modifier =
                refresh.well(focused, isError).semantics {
                    contentDescription = label
                    this.contentType = contentType
                },
                decorator = { inner -> FieldBox(placeholder = null, empty = false, inner) },
            )
        }
    }
}
