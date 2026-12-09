package dev.whsp.ui.common

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What a page deleted, for the list it came from (design/LANGUAGE.md, Confirms): the page closes, and the list puts focus where
 * the item was. One for the app; the list that shows the item takes it ([take]).
 */
class DeletedHere {
    private val deleted = MutableStateFlow<String?>(null)
    val id: StateFlow<String?> = deleted.asStateFlow()

    fun deleted(id: String) {
        deleted.value = id
    }

    /** The list has put focus where [id] was. */
    fun take(id: String) {
        deleted.compareAndSet(id, null)
    }
}

/**
 * Where focus goes once an item of a list is deleted from its page (design/LANGUAGE.md, Confirms): to the row that took its
 * place, the next one, else the one before, else the list's [heading]. Each row says it's there ([row]) and the list says its order
 * ([seen]), so the rows either side of a deleted one are still known once it has gone.
 */
@Stable
class ListFocus {
    private val neighbours = mutableMapOf<String, Pair<String?, String?>>()
    private val requesters = mutableMapOf<String, FocusRequester>()
    private val shown = mutableSetOf<String>()
    private val headingRequester = FocusRequester()

    // The heading takes focus only to be given it: it isn't a stop when moving through the screen.
    private var headingTakesFocus by mutableStateOf(false)

    /** The list's rows, in order: each one's neighbours, kept after it goes. */
    fun seen(ids: List<String>) {
        ids.forEachIndexed { at, id -> neighbours[id] = ids.getOrNull(at - 1) to ids.getOrNull(at + 1) }
    }

    /** Row [id], given focus once the row before or after it is deleted. */
    @Composable
    fun row(id: String): Modifier {
        DisposableEffect(id) {
            shown += id
            onDispose { shown -= id }
        }
        return Modifier.focusRequester(requesters.getOrPut(id) { FocusRequester() })
    }

    /** The list's heading, given focus when nothing is left beside a deleted row. */
    fun heading(): Modifier = Modifier
        .focusRequester(headingRequester)
        .focusProperties { canFocus = headingTakesFocus }
        .onFocusChanged { if (!it.isFocused) headingTakesFocus = false }
        .focusable()

    /** Whether [id] was ever one of this list's rows: another list's delete is that list's to take. */
    fun knows(id: String): Boolean = id in neighbours

    /** Puts focus where [deleted] was. */
    fun after(deleted: String) {
        val (before, next) = neighbours[deleted] ?: (null to null)
        val target = listOfNotNull(next, before).firstOrNull { it in shown }
        if (target != null) {
            requesters[target]?.requestFocus()
        } else {
            headingTakesFocus = true
            headingRequester.requestFocus()
        }
    }
}

/** A [ListFocus] for a list of [ids], which puts focus where an item [DeletedHere] says its page deleted was. */
@Composable
fun rememberListFocus(ids: List<String>, deletedHere: DeletedHere): ListFocus {
    val focus = remember { ListFocus() }
    SideEffect { focus.seen(ids) }
    val deleted by deletedHere.id.collectAsState()
    LaunchedEffect(deleted) {
        // Only an item this list showed: the inbox and Topics share the one DeletedHere.
        val id = deleted?.takeIf { focus.knows(it) } ?: return@LaunchedEffect
        // A frame first, so the rows are laid out after the page that closed.
        withFrameNanos {}
        withFrameNanos {}
        focus.after(id)
        deletedHere.take(id)
    }
    return focus
}
