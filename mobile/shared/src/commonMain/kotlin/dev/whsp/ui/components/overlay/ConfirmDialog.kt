package dev.whsp.ui.components.overlay

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Every question asked before something that can't be taken back (design/LANGUAGE.md, Confirms), the web's `ConfirmDialog`:
 * [keep] and the [confirm] button with its [icon] ([ConfirmActions]), which spins in the icon's place while it's [busy]. While busy nothing closes it; a refusal
 * keeps it open with why ([error]), so it can be tried again. It closes when whoever shows it stops ([visible]). Its top rule is
 * danger, as every confirm here asks about a loss; [destructive] is for the confirm button alone.
 */
@Composable
fun ConfirmDialog(
    visible: Boolean,
    title: String,
    text: String,
    keep: String,
    confirm: String,
    icon: ImageVector,
    busy: Boolean,
    onConfirm: () -> Unit,
    onKeep: () -> Unit,
    error: String? = null,
    destructive: Boolean = true,
) {
    Dialog(visible = visible, onDismiss = { if (!busy) onKeep() }, title = title, text = text, busy = busy, error = error) {
        ConfirmActions(keep, confirm, icon, busy, onConfirm, onKeep, destructive)
    }
}
