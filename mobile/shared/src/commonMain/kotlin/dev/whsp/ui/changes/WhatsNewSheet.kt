package dev.whsp.ui.changes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.composeunstyled.Text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.changes.ChangeList
import dev.whsp.ui.components.overlay.BottomSheet
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.changes_popup_all
import dev.whsp.ui.resources.changes_popup_description
import dev.whsp.ui.resources.changes_popup_more
import dev.whsp.ui.resources.changes_popup_ok
import dev.whsp.ui.resources.changes_popup_title
import dev.whsp.ui.resources.changes_sheet
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The pop-up after an update (design/changelog.md, When the pop-up shows): over the inbox while [popup] isn't null, its notable
 * changes and a count of the rest. Got it, the close button, a swipe or the scrim call [onDismiss]; See every change calls
 * [onSeeAll]. Both mark it seen. [modifier] is the sheet's heading's.
 */
@Composable
fun WhatsNewSheet(popup: WhatsNewPopup?, onDismiss: () -> Unit, onSeeAll: () -> Unit, modifier: Modifier = Modifier) {
    // The last pop-up stays drawn while the sheet slides away.
    var shown by remember { mutableStateOf(popup) }
    if (popup != null) shown = popup
    val current = shown ?: return
    val colors = WhspTheme.colors
    BottomSheet(visible = popup != null, onDismiss = onDismiss, label = stringResource(Res.string.changes_sheet)) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.one)) {
            Text(stringResource(Res.string.changes_popup_title, current.version), style = WhspTheme.type.strong, color = colors.fgPrimary)
            Text(stringResource(Res.string.changes_popup_description), style = WhspTheme.type.sentence, color = colors.fgMuted)
        }
        ChangeList(current.shown)
        if (current.more > 0) {
            Text(pluralStringResource(Res.plurals.changes_popup_more, current.more, current.more), style = WhspTheme.type.caption, color = colors.fgMuted)
        }
        Button(stringResource(Res.string.changes_popup_ok), onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        Button(stringResource(Res.string.changes_popup_all), onClick = onSeeAll, modifier = Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary)
    }
}
