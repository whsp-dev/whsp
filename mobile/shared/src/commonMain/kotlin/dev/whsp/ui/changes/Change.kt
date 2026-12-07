package dev.whsp.ui.changes

import androidx.compose.runtime.Immutable
import org.jetbrains.compose.resources.StringResource

/** What a change is: something new, something better, or something fixed. */
enum class ChangeKind { New, Better, Fixed }

/** The platforms the app is built for: a change may reach one of them only. */
enum class ChangePlatform { Android, Ios }

/** One change in the change log (design/changelog.md): its [text] in every locale, [notable] when it's worth the pop-up. */
@Immutable
data class Change(val id: String, val kind: ChangeKind, val text: StringResource, val notable: Boolean, val platforms: Set<ChangePlatform>)

/** One release of the app, by its [version], with the day it was cut ([date], `YYYY-MM-DD`). */
@Immutable
data class Release(val version: String, val date: String, val changes: List<Change>)

/** The platform this build runs on. */
internal expect val currentPlatform: ChangePlatform
