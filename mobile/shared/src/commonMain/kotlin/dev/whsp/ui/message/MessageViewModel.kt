package dev.whsp.ui.message

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.data.InboxEvent
import dev.whsp.data.InboxSource
import dev.whsp.data.OpenedMessage
import dev.whsp.data.Session
import dev.whsp.data.SessionState
import dev.whsp.data.openMessage
import dev.whsp.ui.common.Doing
import dev.whsp.ui.common.MIN_BUSY_MS
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.atLeast
import dev.whsp.ui.common.errorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The message [id] on its own, opened from the cache with its topic's key, or shown at once when the inbox [handoff] has it open
 * already: opening it marks it read on this phone. It's gone when the server no longer holds it, whoever deleted it (a confirm
 * that was asking goes with it); deleting it here asks first, the confirm kept in [savedState] so it survives the process being
 * stopped, and closes the screen once the server has it gone. Refused, the confirm stays up with why.
 */
class MessageViewModel(
    private val id: String,
    private val source: InboxSource,
    private val session: Session,
    private val opening: CoroutineDispatcher = Dispatchers.Default,
    private val minBusyMs: Long = MIN_BUSY_MS,
    handoff: MessageHandoff = MessageHandoff(),
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    private val mutableState =
        MutableStateFlow(handedOver(handoff.take(id)).copy(confirmingDelete = savedState.get<Boolean>(CONFIRMING) ?: false))
    val uiState: StateFlow<MessageUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch { open() }
        viewModelScope.launch {
            source.events.collect { event ->
                val message = mutableState.value.message
                val gone =
                    event is InboxEvent.Removed &&
                        (id in event.ids || (message != null && event.topics[message.topicId]?.let { (message.relay.seq ?: 0) < it } == true))
                // Deleting it here removes it too, before the delete returns: that closes the screen, it isn't "gone".
                if (gone && !mutableState.value.deleting && !mutableState.value.deleted) goneNow()
            }
        }
    }

    /** Delete: asks first. */
    fun onDelete() {
        if (mutableState.value.message == null) return
        setConfirming(true)
    }

    /** Keep it, or the confirm dismissed: not while it's being deleted. Why it was refused goes with it. */
    fun onKeep() {
        if (mutableState.value.deleting) return
        setConfirming(false)
    }

    /** Deletes it; refused, the confirm stays up with why, to try again. */
    fun onConfirmDelete() {
        val message = mutableState.value.message ?: return
        if (mutableState.value.deleting) return
        mutableState.value = mutableState.value.copy(deleting = true, error = null)
        viewModelScope.launch {
            try {
                atLeast(minBusyMs) { source.delete(message.topicId, id) }
                savedState[CONFIRMING] = false
                mutableState.value = mutableState.value.copy(deleting = false, deleted = true, confirmingDelete = false)
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                // Refused or unreachable: the message stays, and the confirm says why.
                mutableState.value = mutableState.value.copy(deleting = false, error = errorMessage(e, Doing.Delete))
            }
        }
    }

    private fun setConfirming(open: Boolean, error: UiMessage? = null) {
        savedState[CONFIRMING] = open
        mutableState.value = mutableState.value.copy(confirmingDelete = open, error = error)
    }

    /** No longer held: the screen says so, and a confirm that was asking goes. */
    private fun goneNow() {
        savedState[CONFIRMING] = false
        mutableState.value = mutableState.value.copy(gone = true, message = null, confirmingDelete = false)
    }

    private fun topics() = (session.state.value as? SessionState.Unlocked)?.vault?.topics.orEmpty().associateBy { it.topicId }

    private fun handedOver(message: OpenedMessage?) = MessageUiState(message = message, topicName = message?.let { topics()[it.topicId]?.name }.orEmpty())

    private suspend fun open() {
        mutableState.value.message?.let { given ->
            if (!given.read) source.markRead(listOf(id))
            return
        }
        val topics = topics()
        val cached = source.get(listOf(id)).firstOrNull()
        val message = cached?.let { withContext(opening) { openMessage(it, topics) } }
        if (message == null) {
            goneNow()
            return
        }
        mutableState.value = mutableState.value.copy(message = message, topicName = topics[message.topicId]?.name.orEmpty())
        if (!message.read) source.markRead(listOf(id))
    }

    private companion object {
        // The saved state's key: Delete is asking first.
        const val CONFIRMING = "confirming"
    }
}
