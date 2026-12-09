package dev.whsp.ui.components.overlay

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonVariant

/**
 * A confirm's two answers: [keep] (outline), off while the other is [busy], and [confirm] with its action's [icon], red when
 * [destructive], whose spinner takes the icon's place while it's under way: the one button that spins (design/LANGUAGE.md,
 * Confirms).
 */
// Both go into the dialog's row of actions, which lays them out; a wrapper here would break that row.
@Suppress("MultipleEmitters", "ModifierMissing")
@Composable
fun ConfirmActions(keep: String, confirm: String, icon: ImageVector, busy: Boolean, onConfirm: () -> Unit, onKeep: () -> Unit, destructive: Boolean = true) {
    Button(keep, onClick = onKeep, variant = ButtonVariant.Secondary, enabled = !busy)
    Button(confirm, onClick = onConfirm, icon = icon, busy = busy, variant = if (destructive) ButtonVariant.Destructive else ButtonVariant.Primary)
}
