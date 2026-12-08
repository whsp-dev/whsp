package dev.whsp.ui.components.overlay

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.composables.core.ModalBottomSheet
import com.composables.core.Scrim
import com.composables.core.Sheet
import com.composables.core.SheetDetent
import com.composables.core.rememberModalBottomSheetState
import dev.whsp.ui.components.layout.ColumnMax

/**
 * A sheet that slides up from the bottom edge while [visible], over a dimmed screen; a swipe down, Back or a tap outside closes it.
 * On a wide window it keeps to the app's column ([ColumnMax]), centred, rather than spanning the screen.
 */
@Composable
fun BottomSheet(visible: Boolean, onDismiss: () -> Unit, label: String, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(initialDetent = if (visible) SheetDetent.FullyExpanded else SheetDetent.Hidden)
    LaunchedEffect(visible) { state.targetDetent = if (visible) SheetDetent.FullyExpanded else SheetDetent.Hidden }
    ModalBottomSheet(state = state, onDismiss = onDismiss) {
        Scrim(scrimColor = Color.Black.copy(alpha = SCRIM), enter = fadeIn(tween(FADE_MS)), exit = fadeOut(tween(FADE_MS)))
        // Above the keyboard while it's up (its inset takes in the navigation bar's, which the panel then leaves out), and what
        // doesn't fit over it scrolls, so a form's button is never under the keyboard.
        Sheet(Modifier.widthIn(max = ColumnMax).fillMaxWidth().imePadding()) {
            SheetPanelContent(
                label = label,
                onClose = onDismiss,
                modifier = Modifier.verticalScroll(rememberScrollState()),
                aboveNavigationBar = true,
                content = content,
            )
        }
    }
}
