package dev.whsp.ui.topic

import androidx.compose.runtime.Immutable
import dev.whsp.core.WhspProtocol
import dev.whsp.ui.common.UiMessage

/** What a press on the topic's screen is waiting for: its button shows the spinner, and the others wait. */
enum class TopicWork { Rename, Delete, Send, NewUrl }

/**
 * One topic (docs/MOBILE.md, A5): its [name], when it was added, its [publicKey] (never the secret key, which the web keeps) and
 * whether it's [muted]. [gone] when it left the vault on another device;
 * [deleted] once this phone deleted it, so the screen closes. [renaming] while the Rename sheet is up, with what went wrong there;
 * [confirmingDelete] while Delete asks first; [error] for a failure of mute or delete, under the heading. [sending] while the Send
 * a test sheet is up, at [priority] and kept [ttl] seconds, one of [lifetimes]: [sent] once a test went (until the next), [justSent] for the moment its button says so, and
 * [sendError] for one that didn't. A [webhook] topic has its [webhookUrl] in place of the publish key (null when this vault has
 * no token for it), shown only up to [webhookUrlShown] characters until revealed; [confirmingNewUrl] while New URL asks first,
 * and [newUrl] once it made one here. [paused] says why the server takes no messages for it while it's past the plan's topic
 * cap, or no longer carries it at all (null while it takes them): Send a test waits.
 */
@Immutable
data class TopicUiState(
    val name: String = "",
    val addedAtMs: Long = 0,
    val publicKey: String = "",
    val muted: Boolean = false,
    val gone: Boolean = false,
    val deleted: Boolean = false,
    val working: TopicWork? = null,
    val error: UiMessage? = null,
    val renaming: Boolean = false,
    val nameError: UiMessage? = null,
    val sheetError: UiMessage? = null,
    val confirmingDelete: Boolean = false,
    val sending: Boolean = false,
    val priority: Int = DEFAULT_PRIORITY,
    val lifetimes: List<Int> = lifetimesUpTo(WhspProtocol.DEFAULT_TTL_SECONDS),
    val ttl: Int = WhspProtocol.DEFAULT_TTL_SECONDS,
    val sent: Boolean = false,
    val justSent: Boolean = false,
    val sendError: UiMessage? = null,
    val webhook: Boolean = false,
    val webhookUrl: String? = null,
    val webhookUrlShown: Int = 0,
    val newUrl: Boolean = false,
    val confirmingNewUrl: Boolean = false,
    val paused: UiMessage? = null,
    /** Whether [paused] says the server won't take the topic back at all, rather than that the plan pauses it: its alert's icon. */
    val notCarried: Boolean = false,
)

/** A message's priority unless the sender picks another (docs/PROTOCOL.md). */
const val DEFAULT_PRIORITY = 3
