package dev.whsp.ui.app

import androidx.navigation3.runtime.NavKey

/**
 * Opens message [id] on top, unless it's already there. [besideList], it takes the place of a message open beside the inbox, so
 * Back goes to the inbox rather than through every message read.
 */
internal fun MutableList<NavKey>.openMessage(id: String, besideList: Boolean) {
    val key = AppKey.Message(id)
    when {
        lastOrNull() == key -> Unit
        besideList && lastOrNull() is AppKey.Message -> set(lastIndex, key)
        else -> add(key)
    }
}

/**
 * Opens message [id] for a notification's tap. [besideList], whatever was open over the inbox (Settings, Topics, a topic) closes
 * first, so the message opens beside the inbox with its row selected, as a tap in the inbox opens it, and Back goes to the inbox.
 * One screen at a time, it goes on top of whatever is open, and Back goes there.
 */
internal fun MutableList<NavKey>.openRequestedMessage(id: String, besideList: Boolean) {
    val home = indexOf(AppKey.Home)
    if (besideList && home >= 0) {
        // A message already open beside the inbox stays to be replaced, so the panes don't slide.
        val keep = if (getOrNull(home + 1) is AppKey.Message) home + 2 else home + 1
        while (size > keep) removeAt(lastIndex)
    }
    openMessage(id, besideList)
}

/** Opens topic [id] as [openMessage] opens a message: [besideList], it takes the place of the one open beside Topics. */
internal fun MutableList<NavKey>.openTopic(id: String, besideList: Boolean) {
    val key = AppKey.Topic(id)
    when {
        lastOrNull() == key -> Unit
        besideList && lastOrNull() is AppKey.Topic -> set(lastIndex, key)
        else -> add(key)
    }
}

/**
 * The screen under [key] (its topmost place on the stack), or null. A detail is beside its list only while its list is right
 * under it ([ListDetailStrategy]); over anything else it's a screen of its own, back arrow and all, however wide the window.
 */
internal fun List<NavKey>.below(key: NavKey): NavKey? = getOrNull(lastIndexOf(key) - 1)

/**
 * What's [below] [key], kept once [key] leaves the stack: a message replaced beside the inbox, or closing, is still drawn for a frame
 * or two (its exit), and should keep the look it had rather than turn into a screen of its own, back arrow and all.
 */
internal class Below(private val key: NavKey) {
    private var last: NavKey? = null

    fun of(stack: List<NavKey>): NavKey? {
        if (key in stack) last = stack.below(key)
        return last
    }
}
