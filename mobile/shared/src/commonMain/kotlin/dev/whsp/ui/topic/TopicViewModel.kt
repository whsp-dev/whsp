package dev.whsp.ui.topic

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.data.TopicNameRefused
import dev.whsp.data.Topics
import dev.whsp.ui.common.Doing
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.errorMessage
import dev.whsp.ui.common.topicNameMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One topic, by [topicId] (docs/MOBILE.md, A5): its publish key and the `whsp pub` line, which need no network, and mute, rename
 * and delete, which save the vault. Which sheet or confirm is up is kept in [savedState], so it survives the process being stopped.
 */
class TopicViewModel(private val topicId: String, private val topics: Topics, private val savedState: SavedStateHandle) : ViewModel() {
    private data class Local(
        val working: TopicWork? = null,
        val error: UiMessage? = null,
        val nameError: UiMessage? = null,
        val sheetError: UiMessage? = null,
        // A mute switched and not yet saved: the switch shows it at once (a toggle's own look is its result).
        val muting: Boolean? = null,
        val deleted: Boolean = false,
    )

    private val local = MutableStateFlow(Local())
    private val renaming = MutableStateFlow(savedState.get<Boolean>(RENAMING) ?: false)
    private val confirming = MutableStateFlow(savedState.get<Boolean>(CONFIRMING) ?: false)

    val uiState: StateFlow<TopicUiState> =
        combine(topics.vault, local, renaming, confirming) { vault, local, renaming, confirming ->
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
                renaming = renaming && topic != null,
                nameError = local.nameError,
                sheetError = local.sheetError,
                confirmingDelete = confirming && topic != null,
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
                topics.rename(topicId, name)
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
            val error = attempt { topics.delete(topicId) }
            setConfirming(false)
            local.update { it.copy(working = null, error = error, deleted = error == null) }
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

    private fun setRenaming(open: Boolean) {
        savedState[RENAMING] = open
        renaming.value = open
    }

    private fun setConfirming(open: Boolean) {
        savedState[CONFIRMING] = open
        confirming.value = open
    }

    private companion object {
        // The saved state's keys: the Rename sheet is up; Delete is asking first.
        const val RENAMING = "renaming"
        const val CONFIRMING = "confirming"
    }
}
