package dev.whsp.ui.message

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
 * already: opening it marks it read on this phone. It's gone when the server no longer holds it, whoever deleted it; deleting it
 * here closes the screen.
 */
class MessageViewModel(
    private val id: String,
    private val source: InboxSource,
    private val session: Session,
    private val opening: CoroutineDispatcher = Dispatchers.Default,
    private val minBusyMs: Long = MIN_BUSY_MS,
    handoff: MessageHandoff = MessageHandoff(),
) : ViewModel() {
    private val mutableState = MutableStateFlow(handedOver(handoff.take(id)))
    val uiState: StateFlow<MessageUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch { open() }
        viewModelScope.launch {
            source.events.collect { event ->
                val message = mutableState.value.message
                val gone =
                    event is InboxEvent.Removed &&
                        (id in event.ids || (message != null && event.topics[message.topicId]?.let { (message.relay.seq ?: 0) < it } == true))
                if (gone && !mutableState.value.deleted) mutableState.value = mutableState.value.copy(gone = true, message = null)
            }
        }
    }

    fun onDelete() {
        val message = mutableState.value.message ?: return
        mutableState.value = mutableState.value.copy(deleting = true, error = null)
        viewModelScope.launch {
            mutableState.value =
                try {
                    atLeast(minBusyMs) { source.delete(message.topicId, id) }
                    mutableState.value.copy(deleting = false, deleted = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    // Refused or unreachable: the message stays, with the reason under it.
                    mutableState.value.copy(deleting = false, error = errorMessage(e, Doing.Delete))
                }
        }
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
            mutableState.value = mutableState.value.copy(gone = true)
            return
        }
        mutableState.value = mutableState.value.copy(message = message, topicName = topics[message.topicId]?.name.orEmpty())
        if (!message.read) source.markRead(listOf(id))
    }
}
