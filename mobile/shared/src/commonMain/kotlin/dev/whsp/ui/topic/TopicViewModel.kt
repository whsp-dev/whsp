package dev.whsp.ui.topic

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.data.TopicNameRefused
import dev.whsp.data.Topics
import dev.whsp.ui.common.Doing
import dev.whsp.ui.common.MIN_BUSY_MS
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.atLeast
import dev.whsp.ui.common.errorMessage
import dev.whsp.ui.common.topicNameMessage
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
 * and delete, which save the vault, and a test sent from here. A webhook topic has its URL instead, and New URL, which replaces it. Which sheet or confirm is up (and the priority picked) is kept in
 * [savedState], so it survives the process being stopped.
 */
class TopicViewModel(
    private val topicId: String,
    private val topics: Topics,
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

    private data class Sheets(val renaming: Boolean, val confirming: Boolean, val sending: Boolean, val priority: Int, val confirmingNewUrl: Boolean)

    private val local = MutableStateFlow(Local())
    private val sheets = MutableStateFlow(
        Sheets(
            renaming = savedState.get<Boolean>(RENAMING) ?: false,
            confirming = savedState.get<Boolean>(CONFIRMING) ?: false,
            sending = savedState.get<Boolean>(SENDING) ?: false,
            priority = savedState.get<Int>(PRIORITY) ?: DEFAULT_PRIORITY,
            confirmingNewUrl = savedState.get<Boolean>(CONFIRMING_NEW_URL) ?: false,
        ),
    )
    private var settle: Job? = null

    // How much of a webhook URL stays shown while it's concealed: up to and including the token's fixed start.
    private val webhookUrlShown = topics.webhookUrl(WEBHOOK_TOKEN_PREFIX).length

    val uiState: StateFlow<TopicUiState> =
        combine(topics.vault, local, sheets) { vault, local, sheets ->
            val topic = vault?.topics?.firstOrNull { it.topicId == topicId }
            TopicUiState(
                name = topic?.name.orEmpty(),
                addedAtMs = topic?.createdAtMs ?: 0,
                publicKey = topic?.publicKey.orEmpty(),
                muted = local.muting ?: topic?.muted ?: false,
                editable = vault?.isEditable ?: true,
                gone = vault != null && topic == null && !local.deleted && local.working != TopicWork.Delete,
                deleted = local.deleted,
                working = local.working,
                error = local.error,
                renaming = sheets.renaming && topic != null,
                nameError = local.nameError,
                sheetError = local.sheetError,
                confirmingDelete = sheets.confirming && topic != null,
                sending = sheets.sending && topic != null,
                priority = sheets.priority,
                sent = local.sent,
                justSent = local.justSent,
                sendError = local.sendError,
                webhook = topic?.isWebhook ?: false,
                webhookUrl = topic?.webhookToken?.let(topics::webhookUrl),
                webhookUrlShown = webhookUrlShown,
                newUrl = local.newUrl,
                confirmingNewUrl = sheets.confirmingNewUrl && topic?.webhookToken != null,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, TopicUiState())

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

    /** Keep it, or the confirm dismissed: not while the topic is being deleted. */
    fun onKeep() {
        if (local.value.working == TopicWork.Delete) return
        setConfirming(false)
    }

    fun onConfirmDelete() {
        if (local.value.working != null) return
        local.update { it.copy(working = TopicWork.Delete, error = null) }
        viewModelScope.launch {
            val error = attempt { atLeast(minBusyMs) { topics.delete(topicId) } }
            setConfirming(false)
            local.update { it.copy(working = null, error = error, deleted = error == null) }
        }
    }

    /**
     * New URL: asks first when the topic has a URL, which stops working at once (design/webhooks.md); with none in this vault
     * there's nothing to lose, so it makes one straight away.
     */
    fun onNewUrl() {
        // A vault a newer whsp saved is only read here, and the new token would have to be saved in it.
        if (local.value.working != null || !uiState.value.editable) return
        local.update { it.copy(error = null, newUrl = false) }
        if (uiState.value.webhookUrl != null) setConfirmingNewUrl(true) else onConfirmNewUrl()
    }

    /** Keep this URL, or the confirm dismissed: not while the new one is being made. */
    fun onKeepUrl() {
        if (local.value.working == TopicWork.NewUrl) return
        setConfirmingNewUrl(false)
    }

    /** Makes a new URL for this webhook topic; the old one stops at once. What went wrong is said under the heading. */
    fun onConfirmNewUrl() {
        if (local.value.working != null || !uiState.value.editable) return
        local.update { it.copy(working = TopicWork.NewUrl, error = null, newUrl = false) }
        viewModelScope.launch {
            val error = attempt { atLeast(minBusyMs) { topics.newWebhookUrl(topicId) } }
            setConfirmingNewUrl(false)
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

    /** Seals and sends [body] (with [title], when there's one) at the picked priority; the button reads Sent for a moment after. */
    fun onSubmitSend(title: String, body: String) {
        if (local.value.working != null || body.isBlank()) return
        settle?.cancel()
        local.update { it.copy(working = TopicWork.Send, sent = false, justSent = false, sendError = null) }
        viewModelScope.launch {
            try {
                atLeast(minBusyMs) { topics.send(topicId, title.trim().ifEmpty { null }, body.trimEnd(), sheets.value.priority) }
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
        savedState[CONFIRMING_NEW_URL] = next.confirmingNewUrl
    }

    private companion object {
        // The saved state's keys: the Rename sheet is up; Delete is asking first; the Send sheet is up, at this priority.
        const val RENAMING = "renaming"
        const val CONFIRMING = "confirming"
        const val SENDING = "sending"
        const val CONFIRMING_NEW_URL = "confirmingNewUrl"
        const val PRIORITY = "priority"

        // How long Send reads Sent after a test went, as on the web.
        const val SENT_MS = 2000L

        // A webhook token's fixed start (docs/PROTOCOL.md §1), which a concealed URL still shows.
        const val WEBHOOK_TOKEN_PREFIX = "whsp_hook_"
    }
}
