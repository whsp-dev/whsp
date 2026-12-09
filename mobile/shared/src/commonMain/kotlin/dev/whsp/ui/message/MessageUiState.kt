package dev.whsp.ui.message

import androidx.compose.runtime.Immutable
import dev.whsp.data.OpenedMessage
import dev.whsp.ui.common.UiMessage

/** One message on its own: opening, opened, or gone (deleted, or expired, here or elsewhere). */
@Immutable
data class MessageUiState(
    val message: OpenedMessage? = null,
    val topicName: String = "",
    val gone: Boolean = false,
    /** Delete is asking first; while [deleting] its Delete spins, and [error] says in it why a delete was refused. */
    val confirmingDelete: Boolean = false,
    val deleting: Boolean = false,
    val error: UiMessage? = null,
    /** Deleted from this screen: the screen closes. */
    val deleted: Boolean = false,
)
