package dev.whsp.ui.devices

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.data.Devices
import dev.whsp.data.WakeUps
import dev.whsp.ui.common.Doing
import dev.whsp.ui.common.MIN_BUSY_MS
import dev.whsp.ui.common.atLeast
import dev.whsp.ui.common.errorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * The account's devices (PLAN.md L5, design/devices.html): the list, read when the screen opens, removing one (which signs it out
 * there), and replacing one to make room for this device. The list is read again when this device's registration goes through or
 * is refused, so after a Replace it shows here.
 */
class DevicesViewModel(private val devices: Devices, wakeUps: WakeUps, private val clock: Clock = Clock.System, private val minBusyMs: Long = MIN_BUSY_MS) :
    ViewModel() {
    private val state = MutableStateFlow<DevicesUiState>(DevicesUiState.Loading)
    val uiState: StateFlow<DevicesUiState> = state.asStateFlow()

    init {
        load()
        viewModelScope.launch { wakeUps.refusal.drop(1).collect { if (state.value is DevicesUiState.Success) load() } }
    }

    /** Reads the list again: on opening, and Try again after it couldn't be read. */
    fun onRetry() {
        if (state.value !is DevicesUiState.Success) state.value = DevicesUiState.Loading
        load()
    }

    /** Removes device [id] (after the dialog asked): it's signed out there. */
    fun onRemove(id: String) = act(id, replace = false)

    /** Remove asks first: what went wrong before isn't this removal's, so it goes, and the dialog starts clean. */
    fun onAsk() = clearError()

    /** Keep it in the dialog that asked: why a removal was refused goes with it. */
    fun onKeep() = clearError()

    private fun clearError() {
        state.update { (it as? DevicesUiState.Success)?.copy(error = null) ?: it }
    }

    /** Removes device [id] to make room, and this device registers again. */
    fun onReplace(id: String) = act(id, replace = true)

    private fun load() {
        viewModelScope.launch {
            try {
                val list = devices.refresh()
                state.update { was ->
                    (was as? DevicesUiState.Success)?.copy(list = list, nowMs = now()) ?: DevicesUiState.Success(list, now())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (
                // No connection, the server's refusal: said where the list would be, with Try again; a list shown stays.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                val message = errorMessage(e, Doing.Load)
                state.update { was -> (was as? DevicesUiState.Success)?.copy(error = message) ?: DevicesUiState.Error(message) }
            }
        }
    }

    private fun act(id: String, replace: Boolean) {
        val shown = state.value as? DevicesUiState.Success ?: return
        if (shown.busy) return
        state.value = if (replace) shown.copy(replacing = id, error = null) else shown.copy(removing = id, error = null)
        viewModelScope.launch {
            try {
                atLeast(minBusyMs) { if (replace) devices.replace(id) else devices.remove(id) }
                val list = devices.list.value
                state.update { was -> (was as? DevicesUiState.Success)?.copy(list = list ?: was.list, removing = null, replacing = null) ?: was }
            } catch (e: CancellationException) {
                throw e
            } catch (
                // Every failure is the person's to read: no connection, the server's refusal. The list stays as it was.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                val message = errorMessage(e, Doing.RemoveDevice)
                state.update { was -> (was as? DevicesUiState.Success)?.copy(removing = null, replacing = null, error = message) ?: was }
            }
        }
    }

    private fun now() = clock.now().toEpochMilliseconds()
}
