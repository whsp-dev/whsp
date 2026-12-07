package dev.whsp.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import dev.whsp.ui.components.platform.VerticalFold
import dev.whsp.ui.theme.WhspTheme

// The inbox and a message side by side (docs/MOBILE.md, A9): from an upright tablet's width up, the list at a fixed width and the
// message across the rest. The list narrows on a narrower window, so the message keeps the room.
private val TwoPaneFrom = 800.dp
private val ListNarrow = 340.dp
private val ListWide = 400.dp
private val ListWideFrom = 960.dp

// A fold splits the panes only if both sides keep at least this much: a fold near an edge is left alone.
private val PaneMin = 320.dp
private val Hairline = 1.dp

/** How a wide window is split: the list's width, then a [gap] (the hairline, or a hinge's width) before the detail. */
@Immutable
internal data class Panes(val list: Dp, val gap: Dp)

/**
 * The panes for a window [width] wide, or null for one screen at a time. With a [fold] across the window, the split sits on it,
 * so neither pane is cut by the crease or the hinge.
 */
internal fun panes(width: Dp, fold: VerticalFold?): Panes? = when {
    width < TwoPaneFrom -> null
    fold != null && fold.start >= PaneMin && width - fold.end >= PaneMin -> Panes(fold.start, max(Hairline, fold.end - fold.start))
    else -> Panes(if (width >= ListWideFrom) ListWide else ListNarrow, Hairline)
}

private const val PANE = "whsp.pane"
private const val LIST = "list"
private const val DETAIL = "detail"

private const val EMPTY = "whsp.empty"

/** What a list's detail pane shows with nothing open beside it. */
internal class EmptyPane(val content: @Composable () -> Unit)

/** An entry's metadata: it's the list of a list-detail pair ([ListDetailStrategy]), with [empty] beside it while nothing is open. */
internal fun listPane(empty: @Composable () -> Unit): Map<String, Any> = mapOf(PANE to LIST, EMPTY to EmptyPane(empty))

/** An entry's metadata: it opens beside the list under it, on a wide window ([ListDetailStrategy]). */
internal val detailPane: Map<String, Any> = mapOf(PANE to DETAIL)

/**
 * Lays out the back stack as two panes while there are [panes]: the list ([listPane]) on its own, with its empty pane beside it, or
 * with the detail ([detailPane]) on top of it (the inbox and a message, Topics and a topic). Anything else, or a narrow window, is left to the next strategy, one screen at a time. The
 * stack is the same either way, so turning, folding or unfolding the device keeps the open message open, and Back from it goes to
 * the list.
 */
internal class ListDetailStrategy<T : Any>(private val panes: Panes?) : SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val panes = panes ?: return null
        val last = entries.lastOrNull() ?: return null
        return when (last.metadata[PANE]) {
            LIST -> ListDetailScene(last, null, entries.dropLast(1), panes, emptyOf(last))
            DETAIL ->
                entries.getOrNull(entries.lastIndex - 1)
                    ?.takeIf { it.metadata[PANE] == LIST }
                    ?.let { list -> ListDetailScene(list, last, entries.dropLast(1), panes, emptyOf(list)) }
            else -> null
        }
    }

    private fun emptyOf(list: NavEntry<T>): @Composable () -> Unit = (list.metadata[EMPTY] as? EmptyPane)?.content ?: {}
}

/**
 * The [list] and, beside it, [detail] or [empty]. It's keyed by the list alone: a message opening, changing or closing beside it
 * changes what's in the pane, not the scene, so the screens don't slide.
 */
private class ListDetailScene<T : Any>(
    private val list: NavEntry<T>,
    private val detail: NavEntry<T>?,
    override val previousEntries: List<NavEntry<T>>,
    private val panes: Panes,
    private val empty: @Composable () -> Unit,
) : Scene<T> {
    override val key: Any = SceneKey(list.contentKey)
    override val entries: List<NavEntry<T>> = listOfNotNull(list, detail)
    override val content: @Composable () -> Unit = {
        ListDetail(panes, list = { list.Content() }, detail = detail?.let { entry -> { entry.Content() } }, empty = empty)
    }

    override fun equals(other: Any?): Boolean =
        other is ListDetailScene<*> && list == other.list && detail == other.detail && previousEntries == other.previousEntries && panes == other.panes

    override fun hashCode(): Int = listOf(list, detail, previousEntries, panes).hashCode()

    // Its own kind of key, so it's never taken for the same list's one-pane scene.
    private data class SceneKey(val list: Any)
}

/** The [list] [Panes.list] wide, the hairline (centred in a hinge), then [detail] across the rest, or [empty] with nothing open. */
@Composable
internal fun ListDetail(
    panes: Panes,
    list: @Composable () -> Unit,
    detail: (@Composable () -> Unit)?,
    empty: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxSize()) {
        Box(Modifier.width(panes.list).fillMaxHeight()) { list() }
        Box(Modifier.width(panes.gap).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Box(Modifier.width(Hairline).fillMaxHeight().background(WhspTheme.colors.border))
        }
        Box(Modifier.weight(1f).fillMaxHeight()) { (detail ?: empty)() }
    }
}
