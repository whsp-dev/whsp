package dev.whsp.ui.topic

import androidx.compose.runtime.Immutable
import dev.whsp.ui.common.UiMessage

/** What a press on the topic's screen is waiting for: its button shows the spinner, and the others wait. */
enum class TopicWork { Rename, Delete }

/**
 * One topic (docs/MOBILE.md, A5): its [name], when it was added, its [publicKey] (never the secret key, which the web keeps) and
 * whether it's [muted]. [editable] false for a vault a newer whsp saved. [gone] when it left the vault on another device;
 * [deleted] once this phone deleted it, so the screen closes. [renaming] while the Rename sheet is up, with what went wrong there;
 * [confirmingDelete] while Delete asks first; [error] for a failure of mute or delete, under the heading.
 */
@Immutable
data class TopicUiState(
    val name: String = "",
    val addedAtMs: Long = 0,
    val publicKey: String = "",
    val muted: Boolean = false,
    val editable: Boolean = true,
    val gone: Boolean = false,
    val deleted: Boolean = false,
    val working: TopicWork? = null,
    val error: UiMessage? = null,
    val renaming: Boolean = false,
    val nameError: UiMessage? = null,
    val sheetError: UiMessage? = null,
    val confirmingDelete: Boolean = false,
)
