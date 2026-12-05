package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.composeunstyled.Text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.overlay.BottomSheet
import dev.whsp.ui.components.overlay.Dialog
import dev.whsp.ui.components.overlay.DialogPanelContent
import dev.whsp.ui.components.overlay.SheetPanelContent
import dev.whsp.ui.components.selection.Toggle
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_dialog_delete
import dev.whsp.ui.resources.sample_dialog_keep
import dev.whsp.ui.resources.sample_dialog_text
import dev.whsp.ui.resources.sample_dialog_text_short
import dev.whsp.ui.resources.sample_dialog_title
import dev.whsp.ui.resources.sample_done
import dev.whsp.ui.resources.sample_open_dialog
import dev.whsp.ui.resources.sample_open_sheet
import dev.whsp.ui.resources.sample_sheet_body
import dev.whsp.ui.resources.sample_sheet_label
import dev.whsp.ui.resources.sample_unread_only
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Overlays() {
    var dialog by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    val title = stringResource(Res.string.sample_dialog_title)
    val keep = stringResource(Res.string.sample_dialog_keep)
    val delete = stringResource(Res.string.sample_dialog_delete)
    val sheetLabel = stringResource(Res.string.sample_sheet_label)
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
        DialogPanelContent(title = title, text = stringResource(Res.string.sample_dialog_text)) {
            Button(keep, onClick = {}, variant = ButtonVariant.Secondary)
            Button(delete, onClick = {}, variant = ButtonVariant.Destructive)
        }
        SheetPanelContent(label = sheetLabel, onClose = {}) {
            Text(stringResource(Res.string.sample_sheet_body), style = WhspTheme.type.sentence, color = WhspTheme.colors.fgMuted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
            Button(stringResource(Res.string.sample_open_dialog), onClick = { dialog = true }, variant = ButtonVariant.Secondary)
            Button(stringResource(Res.string.sample_open_sheet), onClick = { sheet = true }, variant = ButtonVariant.Secondary)
        }
    }
    Dialog(visible = dialog, onDismiss = { dialog = false }, title = title, text = stringResource(Res.string.sample_dialog_text_short)) {
        Button(keep, onClick = { dialog = false }, variant = ButtonVariant.Secondary)
        Button(delete, onClick = { dialog = false }, variant = ButtonVariant.Destructive)
    }
    BottomSheet(visible = sheet, onDismiss = { sheet = false }, label = sheetLabel) {
        Toggle(checked = true, onCheckedChange = {}, label = stringResource(Res.string.sample_unread_only))
        Button(stringResource(Res.string.sample_done), onClick = { sheet = false })
    }
}
