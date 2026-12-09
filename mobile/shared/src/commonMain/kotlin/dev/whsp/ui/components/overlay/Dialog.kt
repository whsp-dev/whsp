package dev.whsp.ui.components.overlay

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.composables.core.Dialog
import com.composables.core.DialogPanel
import com.composables.core.DialogProperties
import com.composables.core.Scrim
import com.composables.core.rememberDialogState

// ui/alert-dialog: `max-w-md`, 1rem from either edge, `p-5`, `gap-4`, on `bg-black/70`, fading in and out (tw-animate's 150 ms).
internal val DialogMaxWidth = 448.dp
private val ScreenMargin = 16.dp
internal const val SCRIM = 0.7f
internal const val FADE_MS = 150

/**
 * A question that stops everything else until it's answered (the web's alert dialog: "Delete “alerts”?"), shown while [visible].
 * Back and a tap outside answer it with [onDismiss], unless it's [busy]: what it asked is under way and can't be called back.
 * [error] says why it was refused.
 */
@Composable
fun Dialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    text: String,
    destructive: Boolean = true,
    busy: Boolean = false,
    error: String? = null,
    actions: @Composable () -> Unit,
) {
    val state = rememberDialogState(initiallyVisible = visible)
    LaunchedEffect(visible) { state.visible = visible }
    Dialog(state = state, properties = DialogProperties(dismissOnBackPress = !busy, dismissOnClickOutside = !busy), onDismiss = onDismiss) {
        Scrim(scrimColor = Color.Black.copy(alpha = SCRIM), enter = fadeIn(tween(FADE_MS)), exit = fadeOut(tween(FADE_MS)))
        Box(Modifier.fillMaxSize().padding(ScreenMargin), contentAlignment = Alignment.Center) {
            DialogPanel(enter = fadeIn(tween(FADE_MS)), exit = fadeOut(tween(FADE_MS))) {
                DialogPanelContent(title = title, text = text, destructive = destructive, error = error, actions = actions)
            }
        }
    }
}
