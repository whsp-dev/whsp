package dev.whsp.ui.topics

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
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
import kotlinx.coroutines.launch

/**
 * The topics list and its Add sheet (docs/MOBILE.md, A5). The vault is in memory once unlocked, so the list shows at once; opening
 * it fetches the vault again quietly, for a topic made elsewhere, and which topics the server has paused, which it asks again
 * each time it comes back to the front. Whether the sheet is up
 * is kept in [savedState], so it survives the process being stopped, and so is the way picked for the new topic: Sealed or
 * Webhook, [server] sealing a webhook topic's messages. [startAdding] opens it once, for the inbox's Add topic. Once a topic is added, Add topic reads Added for a moment,
 * and the topic is [TopicsUiState.added] until it's opened beside the list.
 */
class TopicsViewModel(
    private val topics: Topics,
    private val savedState: SavedStateHandle,
    private val server: String,
    startAdding: Boolean = false,
    private val minBusyMs: Long = MIN_BUSY_MS,
) : ViewModel() {
    private data class Local(
        val busy: Boolean = false,
        val nameError: UiMessage? = null,
        val sheetError: UiMessage? = null,
        val justAdded: Boolean = false,
        val added: String? = null,
    )

    private val adding = MutableStateFlow(savedState.get<Boolean>(ADDING) ?: false)
    private val local = MutableStateFlow(Local())
    private val webhook = MutableStateFlow(savedState.get<Boolean>(WEBHOOK) ?: false)

    // Turns Added back into Add topic.
    private var settle: Job? = null

    // Whether the screen has come to the front yet: the first time, init's refresh has just asked which topics are paused.
    private var shown = false

    val uiState: StateFlow<TopicsUiState> =
        combine(combine(topics.vault, topics.paused, topics.gone, ::Triple), adding, local, webhook) { (vault, paused, gone), open, local, webhook ->
            TopicsUiState(
                topics = vault?.topics.orEmpty().map {
                    TopicItem(it.topicId, it.name, it.createdAtMs, it.muted, it.isWebhook, paused = it.topicId in paused.ids, gone = it.topicId in gone)
                },
                adding = open,
                busy = local.busy,
                nameError = local.nameError,
                sheetError = local.sheetError,
                justAdded = local.justAdded,
                added = local.added,
                webhook = webhook,
                server = server,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, TopicsUiState(adding = adding.value, server = server))

    init {
        if (startAdding && savedState.get<Boolean>(STARTED) == null) setAdding(true)
        savedState[STARTED] = true
        viewModelScope.launch { topics.refresh() }
    }

    /**
     * The screen came to the front again (the app back from the background, or the screen shown again): which topics are
     * paused is asked again, so a plan grown elsewhere (paid for on the web) shows at once.
     */
    fun onShown() {
        if (!shown) {
            shown = true
            return
        }
        viewModelScope.launch { topics.refreshPaused() }
    }

    /** The way the new topic receives messages was picked: by [webhook], or sealed. Not while it's being made. */
    fun onWay(webhook: Boolean) {
        if (local.value.busy) return
        savedState[WEBHOOK] = webhook
        this.webhook.value = webhook
    }

    /** The sheet opens as the form opens on the web: sealed picked, whatever was picked the last time. */
    fun onAdd() {
        local.value = Local()
        onWay(false)
        setAdding(true)
    }

    /** The sheet closed (Close, a swipe, Back): not while its topic is being saved. */
    fun onDismissAdd() {
        if (local.value.busy) return
        local.value = Local()
        setAdding(false)
    }

    /** The topic just added was opened beside the list, or there's no room for it there: it's not opened again. */
    fun onAddedOpened() {
        local.update { it.copy(added = null) }
    }

    /** The name was edited: what was wrong with the last one no longer applies. */
    fun onNameEdited() {
        local.update { if (it.busy) it else it.copy(nameError = null) }
    }

    fun onSubmit(name: String) {
        if (local.value.busy) return
        settle?.cancel()
        local.value = Local(busy = true)
        viewModelScope.launch {
            try {
                val webhook = uiState.value.webhook
                val topic = atLeast(minBusyMs) { topics.add(name, webhook) }
                local.value = Local(justAdded = true, added = topic.topicId)
                setAdding(false)
                settle = viewModelScope.launch {
                    delay(ADDED_MS)
                    local.update { it.copy(justAdded = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: TopicNameRefused) {
                local.value = Local(nameError = topicNameMessage(e.problem))
            } catch (
                // Every other failure is shown in the sheet, the name kept, so Add can be pressed again.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                val message = errorMessage(e, Doing.Vault)
                local.value = if (e.isAboutTheName()) Local(nameError = message) else Local(sheetError = message)
            }
        }
    }

    private fun setAdding(open: Boolean) {
        savedState[ADDING] = open
        adding.value = open
    }

    private companion object {
        // The saved state's keys: the Add sheet is up; the screen has opened once (so startAdding opens the sheet only then).
        const val ADDING = "adding"
        const val STARTED = "started"

        // The way picked in the sheet: true for webhook.
        const val WEBHOOK = "webhook"

        // How long Add topic reads Added after a topic was added, as Send reads Sent.
        const val ADDED_MS = 2000L
    }
}

/** A refusal shown under the name rather than above the button: the account can't take another topic. */
internal fun Throwable.isAboutTheName(): Boolean = this is ServerRefusal && (code == ErrorCode.TOPIC_LIMIT || code == ErrorCode.TOPIC_TAKEN)
