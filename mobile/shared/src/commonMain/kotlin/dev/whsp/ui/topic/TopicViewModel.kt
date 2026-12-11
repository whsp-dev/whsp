package dev.whsp.ui.topic

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspProtocol
import dev.whsp.data.Plan
import dev.whsp.data.TopicNameRefused
import dev.whsp.data.Topics
import dev.whsp.ui.common.Doing
import dev.whsp.ui.common.MIN_BUSY_MS
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.atLeast
import dev.whsp.ui.common.errorMessage
import dev.whsp.ui.common.pausedMessage
import dev.whsp.ui.common.topicNameMessage
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.topic_not_carried
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

/**
 * One topic, by [topicId] (docs/MOBILE.md, A5): its publish key and the `whsp pub` line, which need no network, and mute, rename
 * and delete, which save the vault, and a test sent from here, kept as long as picked, up to the longest the account's [plan]
 * gives. A webhook topic has its URL instead, and New URL, which replaces it. Which sheet or confirm is up (and the priority and
 * lifetime picked) is kept in
 * [savedState], so it survives the process being stopped. Deleting takes it out of the vault before the delete is done: the screen
 * shows it as it was, Delete's spinner up, until the delete is, then closes.
 */
class TopicViewModel(
    private val topicId: String,
    private val topics: Topics,
    private val plan: Plan,
    private val savedState: SavedStateHandle,
    private val minBusyMs: Long = MIN_BUSY_MS,
) : ViewModel() {
    private data class Local(
        val working: TopicWork? = null,
        val error: UiMessage? = null,
        val nameError: UiMessage? = null,
        val sheetError: UiMessage? = null,
        // A mute switched and not yet saved: the switch shows it at once (a toggle's own look is its result).
        val muting: Boolean? = null,
        val deleted: Boolean = false,
        val sent: Boolean = false,
        val justSent: Boolean = false,
        val sendError: UiMessage? = null,
        val newUrl: Boolean = false,
    )

    private data class Sheets(
        val renaming: Boolean,
        val confirming: Boolean,
        val sending: Boolean,
        val priority: Int,
        val ttl: Int?,
        val confirmingNewUrl: Boolean,
    )

    private val local = MutableStateFlow(Local())
    private val sheets = MutableStateFlow(
        Sheets(
            renaming = savedState.get<Boolean>(RENAMING) ?: false,
            confirming = savedState.get<Boolean>(CONFIRMING) ?: false,
            sending = savedState.get<Boolean>(SENDING) ?: false,
            priority = savedState.get<Int>(PRIORITY) ?: DEFAULT_PRIORITY,
            ttl = savedState.get<Int>(TTL),
            confirmingNewUrl = savedState.get<Boolean>(CONFIRMING_NEW_URL) ?: false,
        ),
    )
    private var settle: Job? = null

    // The longest the account's messages are kept, once its plan was read: until then, the protocol's default.
    private val maxTtl = MutableStateFlow(WhspProtocol.DEFAULT_TTL_SECONDS)

    /** The topic as last seen in the vault: shown while it's being deleted here, after it has left the vault. */
    private var last: VaultTopic? = null

    // How much of a webhook URL stays shown while it's concealed: up to and including the token's fixed start.
    private val webhookUrlShown = topics.webhookUrl(WEBHOOK_TOKEN_PREFIX).length

    val uiState: StateFlow<TopicUiState> =
        combine(combine(topics.vault, topics.paused, topics.gone, ::Triple), local, sheets, maxTtl) { (vault, paused, gone), local, sheets, maxTtl ->
            val found = vault?.topics?.firstOrNull { it.topicId == topicId }
            if (found != null) last = found
            val topic = found ?: last.takeIf { local.working == TopicWork.Delete || local.deleted }
            TopicUiState(
                name = topic?.name.orEmpty(),
                addedAtMs = topic?.createdAtMs ?: 0,
                publicKey = topic?.publicKey.orEmpty(),
                muted = local.muting ?: topic?.muted ?: false,
                gone = vault != null && found == null && !local.deleted && local.working != TopicWork.Delete,
                deleted = local.deleted,
                working = local.working,
                error = local.error,
                renaming = sheets.renaming && topic != null,
                nameError = local.nameError,
                sheetError = local.sheetError,
                confirmingDelete = sheets.confirming && topic != null,
                sending = sheets.sending && topic != null,
                priority = sheets.priority,
                lifetimes = lifetimesUpTo(maxTtl),
                ttl = ttl(sheets, maxTtl),
                sent = local.sent,
                justSent = local.justSent,
                sendError = local.sendError,
                webhook = topic?.isWebhook ?: false,
                webhookUrl = topic?.webhookToken?.let(topics::webhookUrl),
                webhookUrlShown = webhookUrlShown,
                newUrl = local.newUrl,
                confirmingNewUrl = sheets.confirmingNewUrl && topic?.webhookToken != null,
                // Not carried at all wins over paused, as on the web: either way the server takes nothing for it.
                paused = when (topicId) {
                    in gone -> UiMessage(Res.string.topic_not_carried)
                    in paused.ids -> pausedMessage(paused.cap)
                    else -> null
                },
                notCarried = topicId in gone,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, TopicUiState())

    /**
     * The screen came to the front (opened, or the app back from the background): which topics are paused is asked again, so a
     * plan grown elsewhere (paid for on the web) turns this one back on without reopening it.
     */
    fun onShown() {
        viewModelScope.launch { topics.refreshPaused() }
        readMaxTtl()
    }

    fun onMute(muted: Boolean) {
        local.update { it.copy(muting = muted, error = null) }
        viewModelScope.launch {
            val error = attempt { topics.setMuted(topicId, muted) }
            local.update { it.copy(muting = null, error = error) }
        }
    }

    fun onRename() {
        local.update { it.copy(nameError = null, sheetError = null) }
        setRenaming(true)
    }

    /** The sheet closed: not while its name is being saved. */
    fun onDismissRename() {
        if (local.value.working == TopicWork.Rename) return
        setRenaming(false)
    }

    fun onNameEdited() {
        local.update { it.copy(nameError = null) }
    }

    fun onSubmitRename(name: String) {
        if (local.value.working != null) return
        local.update { it.copy(working = TopicWork.Rename, nameError = null, sheetError = null) }
        viewModelScope.launch {
            try {
                atLeast(minBusyMs) { topics.rename(topicId, name) }
                local.update { it.copy(working = null) }
                setRenaming(false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: TopicNameRefused) {
                local.update { it.copy(working = null, nameError = topicNameMessage(e.problem)) }
            } catch (
                // Anything else is said in the sheet, the name kept, so Save can be pressed again.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                local.update { it.copy(working = null, sheetError = errorMessage(e, Doing.Vault)) }
            }
        }
    }

    fun onDelete() {
        local.update { it.copy(error = null) }
        setConfirming(true)
    }

    /** Keep it, or the confirm dismissed: not while the topic is being deleted. Why it was refused goes with it. */
    fun onKeep() {
        if (local.value.working == TopicWork.Delete) return
        local.update { it.copy(error = null) }
        setConfirming(false)
    }

    /** Deletes it; refused, the confirm stays up with why, to try again. */
    fun onConfirmDelete() {
        if (local.value.working != null) return
        local.update { it.copy(working = TopicWork.Delete, error = null) }
        viewModelScope.launch {
            val error = attempt { atLeast(minBusyMs) { topics.delete(topicId) } }
            if (error == null) setConfirming(false)
            local.update { it.copy(working = null, error = error, deleted = error == null) }
        }
    }

    /**
     * New URL: asks first when the topic has a URL, which stops working at once (design/webhooks.md); with none in this vault
     * there's nothing to lose, so it makes one straight away.
     */
    fun onNewUrl() {
        if (local.value.working != null) return
        local.update { it.copy(error = null, newUrl = false) }
        if (uiState.value.webhookUrl != null) setConfirmingNewUrl(true) else onConfirmNewUrl()
    }

    /** Keep this URL, or the confirm dismissed: not while the new one is being made. Why it was refused goes with it. */
    fun onKeepUrl() {
        if (local.value.working == TopicWork.NewUrl) return
        local.update { it.copy(error = null) }
        setConfirmingNewUrl(false)
    }

    /**
     * Makes a new URL for this webhook topic; the old one stops at once. What went wrong is said in the confirm, which stays up to
     * try again, or under the heading when there was nothing to confirm.
     */
    fun onConfirmNewUrl() {
        if (local.value.working != null) return
        local.update { it.copy(working = TopicWork.NewUrl, error = null, newUrl = false) }
        viewModelScope.launch {
            val error = attempt { atLeast(minBusyMs) { topics.newWebhookUrl(topicId) } }
            if (error == null) setConfirmingNewUrl(false)
            local.update { it.copy(working = null, error = error, newUrl = error == null) }
        }
    }

    fun onSend() {
        local.update { it.copy(sent = false, justSent = false, sendError = null) }
        save { it.copy(sending = true) }
    }

    /** The sheet closed: not while the test is on its way. */
    fun onDismissSend() {
        if (local.value.working == TopicWork.Send) return
        save { it.copy(sending = false) }
    }

    fun onPriority(priority: Int) {
        save { it.copy(priority = priority) }
    }

    fun onTtl(seconds: Int) {
        save { it.copy(ttl = seconds) }
    }

    /** Seals and sends [body] (with [title], when there's one) at the picked priority; the button reads Sent for a moment after. */
    fun onSubmitSend(title: String, body: String) {
        if (local.value.working != null || body.isBlank()) return
        settle?.cancel()
        local.update { it.copy(working = TopicWork.Send, sent = false, justSent = false, sendError = null) }
        viewModelScope.launch {
            try {
                val picked = sheets.value
                atLeast(minBusyMs) {
                    topics.send(topicId, title.trim().ifEmpty { null }, body.trimEnd(), picked.priority, ttl(picked, maxTtl.value))
                }
                local.update { it.copy(working = null, sent = true, justSent = true) }
                settle = viewModelScope.launch {
                    delay(SENT_MS)
                    local.update { it.copy(justSent = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (
                // Anything that kept it from going is said in the sheet, the text kept, so Send can be pressed again.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                local.update { it.copy(working = null, sendError = errorMessage(e, if (uiState.value.webhook) Doing.Post else Doing.Send)) }
            }
        }
    }

    /** Runs [block]; what went wrong, as the screen says it, or null. */
    private suspend fun attempt(block: suspend () -> Unit): UiMessage? = try {
        block()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (
        // Every failure of a save is said under the heading; the vault held is unchanged.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        errorMessage(e, Doing.Vault)
    }

    /** The lifetime picked, or the first one offered when none was or the account no longer has it (its plan shrank). */
    private fun ttl(sheets: Sheets, maxTtl: Int): Int = sheets.ttl?.takeIf { it in lifetimesUpTo(maxTtl) } ?: defaultLifetime(maxTtl)

    /** Reads the longest the account's messages are kept; one that can't be read leaves the protocol's default offered. */
    private fun readMaxTtl() {
        viewModelScope.launch {
            try {
                plan.refresh()?.let { maxTtl.value = it.maxTtlSeconds }
            } catch (e: CancellationException) {
                throw e
            } catch (
                // The server shortens a lifetime past the account's longest, so the default is a safe offer whatever went wrong.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                log.i { "the plan wasn't read for the lifetimes (${e::class.simpleName})" }
            }
        }
    }

    private fun setRenaming(open: Boolean) = save { it.copy(renaming = open) }

    private fun setConfirming(open: Boolean) = save { it.copy(confirming = open) }

    private fun setConfirmingNewUrl(open: Boolean) = save { it.copy(confirmingNewUrl = open) }

    /** Changes which sheet is up, or the priority picked, and keeps it in the saved state. */
    private fun save(change: (Sheets) -> Sheets) {
        val next = sheets.updateAndGet(change)
        savedState[RENAMING] = next.renaming
        savedState[CONFIRMING] = next.confirming
        savedState[SENDING] = next.sending
        savedState[PRIORITY] = next.priority
        savedState[TTL] = next.ttl
        savedState[CONFIRMING_NEW_URL] = next.confirmingNewUrl
    }

    private companion object {
        // The saved state's keys: the Rename sheet is up; Delete is asking first; the Send sheet is up, at this priority.
        const val RENAMING = "renaming"
        const val CONFIRMING = "confirming"
        const val SENDING = "sending"
        const val CONFIRMING_NEW_URL = "confirmingNewUrl"
        const val PRIORITY = "priority"
        const val TTL = "ttl"

        // How long Send reads Sent after a test went, as on the web.
        const val SENT_MS = 2000L

        val log = WhspLog.logger(LogTag.UI)

        // A webhook token's fixed start (docs/PROTOCOL.md §1), which a concealed URL still shows.
        const val WEBHOOK_TOKEN_PREFIX = "whsp_hook_"
    }
}
