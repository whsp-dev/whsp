package dev.whsp.ui.topics

import androidx.compose.runtime.Immutable
import dev.whsp.ui.common.UiMessage

/**
 * A topic as the list shows it: never its keys, which only its own screen shows (the publish key alone), how it receives
 * messages ([webhook], or sealed), and whether the server has [paused] it (past the plan's topic cap) or no longer carries it at all ([gone]).
 */
@Immutable
data class TopicItem(
    val id: String,
    val name: String,
    val addedAtMs: Long,
    val muted: Boolean,
    val webhook: Boolean = false,
    val paused: Boolean = false,
    val gone: Boolean = false,
)

/**
 * Topics (docs/MOBILE.md, A5): the vault's [topics] in its order. [adding] while the Add sheet is up, [busy] while its topic is made and saved, with what went wrong under
 * the name ([nameError]: the name, or the account's cap) or above the button ([sheetError]: no connection, a refusal). The sheet
 * offers how the topic receives messages, Sealed or Webhook ([server] seals a webhook topic's); [webhook] is the way picked,
 * sealed until another is. [justAdded] for the moment Add topic says a topic was added; [added] is that topic's id until it's
 * opened beside the list, on a wide window.
 */
@Immutable
data class TopicsUiState(
    val topics: List<TopicItem> = emptyList(),
    val adding: Boolean = false,
    val busy: Boolean = false,
    val nameError: UiMessage? = null,
    val sheetError: UiMessage? = null,
    val webhook: Boolean = false,
    val server: String = "",
    val justAdded: Boolean = false,
    val added: String? = null,
)
