package dev.whsp.ui.components.message

import androidx.compose.runtime.Immutable

/** A button a sender attached to a message: its [label] and the [url] it opens. */
@Immutable
data class MessageAction(val label: String, val url: String)
