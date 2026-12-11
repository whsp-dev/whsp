package dev.whsp.ui.components.modifier

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalFocusManager

/**
 * Whether the tap under way began on something that keeps the keyboard ([keepsKeyboard]). One tap is under way at a time, all of
 * it on the main thread, so one flag serves every window (the app's, and each sheet's).
 */
private object FieldTouch {
    var keeps = false
}

/**
 * Puts the keyboard away (clears focus) when a tap anywhere in [content] lands outside a text field: on empty space, text, a
 * button, a chip or a row, which still do what they do. A drag, a scroll or a long press (which selects text) is no tap and
 * leaves it. The app's screens are in one, and each sheet in its own, as a sheet opens in a window of its own.
 */
@Composable
fun ClearFocusOnTap(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val focusManager = LocalFocusManager.current
    Box(
        modifier.pointerInput(focusManager) {
            awaitEachGesture {
                // The initial pass reaches this box before anything in it, so a field's mark comes after the reset.
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                FieldTouch.keeps = false
                var moved = 0f
                var lifted = false
                // Until the finger lifts, goes (a cancelled gesture) or moves past the slop (a drag or a scroll). Held past the
                // long-press timeout it's no tap either: a long press selects text, and clearing focus would drop the selection.
                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (!lifted && moved <= viewConfiguration.touchSlop) {
                        val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull
                        moved += change.positionChange().getDistance()
                        lifted = !change.pressed
                    }
                }
                if (lifted && moved <= viewConfiguration.touchSlop && !FieldTouch.keeps) focusManager.clearFocus()
            }
        },
    ) { content() }
}

/** Marks a text field, or what works on one (a password's Show), so a tap on it keeps the keyboard up ([ClearFocusOnTap]). */
fun Modifier.keepsKeyboard(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        FieldTouch.keeps = true
    }
}
