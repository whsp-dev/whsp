package dev.whsp.ui.topics

import androidx.compose.runtime.Immutable
import dev.whsp.ui.common.UiMessage

/** A topic as the list shows it: never its keys, which only its own screen shows (the publish key alone). */
@Immutable
data class TopicItem(val id: String, val name: String, val addedAtMs: Long, val muted: Boolean)

/**
 * Topics (docs/MOBILE.md, A5): the vault's [topics] in its order; [editable] false for a vault a newer whsp saved, which this app
 * reads but never writes. [adding] while the Add sheet is up, [busy] while its topic is made and saved, with what went wrong under
 * the name ([nameError]: the name, or the account's cap) or above the button ([sheetError]: no connection, a refusal).
 */
@Immutable
data class TopicsUiState(
    val topics: List<TopicItem> = emptyList(),
    val editable: Boolean = true,
    val adding: Boolean = false,
    val busy: Boolean = false,
    val nameError: UiMessage? = null,
    val sheetError: UiMessage? = null,
)
