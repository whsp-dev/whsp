package dev.whsp.ui.components.message

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.message_delete
import dev.whsp.ui.resources.message_mark_read
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

// Past 40 % of the row's width, letting go does it; short of that, the row springs back.
private const val THRESHOLD = 0.4f

/**
 * Swipe actions on a list row, as Android's mail apps have them: towards the start deletes (the danger icon and word revealed at the
 * end), towards the end marks it read ([onMarkRead], when there's one: the phosphor check at the start). Both are also the row's
 * accessibility actions, for a reader who can't swipe.
 */
@Composable
fun SwipeActions(onDelete: () -> Unit, modifier: Modifier = Modifier, onMarkRead: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val colors = WhspTheme.colors
    // The drag moves the row at once, frame by frame; only letting go animates, so nothing a late drag event does can cancel it.
    var offset by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(0) }
    val deleteText = stringResource(Res.string.message_delete)
    val readText = stringResource(Res.string.message_mark_read)
    val most = if (onMarkRead != null) width.toFloat() else 0f
    val drag = rememberDraggableState { delta -> offset = (offset + delta).coerceIn(-width.toFloat(), most) }
    Box(
        modifier
            .onSizeChanged { width = it.width }
            .swipeActionsSemantics(deleteText, onDelete, readText, onMarkRead),
    ) {
        val shown = offset
        if (shown != 0f) {
            val deleting = shown < 0f
            Behind(
                text = if (deleting) deleteText else readText,
                icon = if (deleting) Lucide.Trash2 else Lucide.Check,
                tint = if (deleting) colors.danger else colors.accent,
                atEnd = deleting,
                modifier = Modifier.matchParentSize(),
            )
        }
        Box(
            Modifier
                .offset { IntOffset(offset.roundToInt(), 0) }
                .draggable(
                    drag,
                    Orientation.Horizontal,
                    onDragStopped = {
                        val past = width * THRESHOLD
                        // The action is taken before the row moves: a deleted row leaves the list, and one the server refused comes
                        // back as a new row, in place.
                        val target =
                            when {
                                offset <= -past -> {
                                    onDelete()
                                    -width.toFloat()
                                }
                                offset >= past && onMarkRead != null -> {
                                    onMarkRead()
                                    0f
                                }
                                else -> 0f
                            }
                        animate(offset, target) { value, _ -> offset = value }
                    },
                ),
        ) { content() }
    }
}

/** The swipe's actions for a reader who can't swipe: the row's accessibility actions. */
private fun Modifier.swipeActionsSemantics(deleteText: String, onDelete: () -> Unit, readText: String, onMarkRead: (() -> Unit)?): Modifier = semantics {
    customActions =
        listOfNotNull(
            CustomAccessibilityAction(deleteText) {
                onDelete()
                true
            },
            onMarkRead?.let {
                CustomAccessibilityAction(readText) {
                    it()
                    true
                }
            },
        )
}

/** What a swipe reveals under the row: the action's icon and word, at the side the row moved away from. */
@Composable
private fun Behind(text: String, icon: ImageVector, tint: Color, atEnd: Boolean, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    Row(
        modifier.frame(colors.border).background(colors.bgElevated).padding(horizontal = WhspTheme.spacing.four),
        horizontalArrangement = if (atEnd) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(SmallIcon))
            Text(text, style = WhspTheme.type.caption, color = tint, singleLine = true)
        }
    }
}
