package dev.whsp.ui.changes

import dev.whsp.data.Preferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The pop-up after an update: the unseen notable changes it lists ([shown], at most [POPUP_MAX]) and how many came with them. */
data class WhatsNewPopup(val version: String, val shown: List<Change>, val more: Int)

/** The most the pop-up lists before it counts the rest. */
const val POPUP_MAX = 3

/**
 * What's new (design/changelog.md): this platform's [releases], newest first, and which of them this phone hasn't shown. "Seen"
 * is the newest release shown, kept in [preferences] and never sent anywhere. A phone new to whsp keeps the newest, as nothing is
 * new to it; one that signed in before the change log existed keeps "", older than every version, so each release shows once.
 */
class WhatsNew(private val preferences: Preferences, all: List<Release> = RELEASES, platform: ChangePlatform = currentPlatform) {
    private val newest = all.firstOrNull()?.version.orEmpty()

    val releases: List<Release> =
        all.mapNotNull { release ->
            release.changes.filter { platform in it.platforms }.takeIf { it.isNotEmpty() }?.let { release.copy(changes = it) }
        }

    // Made as the app starts (WhspApp), before a sign-in: a phone that kept an email signed in before this list existed.
    private val mutableSeen =
        MutableStateFlow(preferences.changesSeen ?: (if (preferences.email != null) "" else newest).also { preferences.changesSeen = it })

    /** The newest release this phone has shown. */
    val seen: StateFlow<String> = mutableSeen.asStateFlow()

    /** The releases newer than [seen]. */
    fun unseen(seen: String = this.seen.value): List<Release> = releases.filter { newer(it.version, seen) }

    /** The pop-up for [seen], or null when no unseen change is notable. */
    fun popup(seen: String = this.seen.value): WhatsNewPopup? {
        val all = unseen(seen).flatMap { it.changes }
        val shown = all.filter { it.notable }.take(POPUP_MAX)
        return if (shown.isEmpty()) null else WhatsNewPopup(newest, shown, all.size - shown.size)
    }

    /** Everything is shown: the pop-up goes and the Settings row's square with it. */
    fun markSeen() {
        preferences.changesSeen = newest
        mutableSeen.value = newest
    }
}

/** Whether version [a] (`1.10.0`) comes after [b]; "" comes before every version. */
internal fun newer(a: String, b: String): Boolean {
    val left = a.split('.').filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: 0 }
    val right = b.split('.').filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: 0 }
    for (index in 0 until maxOf(left.size, right.size)) {
        val difference = left.getOrElse(index) { 0 } - right.getOrElse(index) { 0 }
        if (difference != 0) return difference > 0
    }
    return left.size > right.size && right.isEmpty()
}
