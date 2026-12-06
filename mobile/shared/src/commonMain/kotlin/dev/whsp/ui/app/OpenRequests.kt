package dev.whsp.ui.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A message asked to be opened from outside the app (a notification's tap), until the signed-in screens open it. */
class OpenRequests {
    private val pending = MutableStateFlow<String?>(null)

    /** The message id waiting to be opened, if any. */
    val message: StateFlow<String?> = pending.asStateFlow()

    fun open(messageId: String) {
        pending.value = messageId
    }

    /** The message is open: forget the request, so it isn't opened again. */
    fun opened() {
        pending.value = null
    }
}
