package dev.whsp.ui.devices

import androidx.compose.runtime.Immutable
import dev.whsp.data.DeviceList
import dev.whsp.ui.common.UiMessage

/** The account's devices (PLAN.md L5): read from the server, so first [Loading], then the [Success] list or why it couldn't be read. */
@Immutable
sealed interface DevicesUiState {
    data object Loading : DevicesUiState

    data class Error(val message: UiMessage) : DevicesUiState

    /**
     * The [list] as read at [nowMs], which says how long ago each one was active. [removing] is the device going, by id, and
     * [replacing] the one going to make room for this device; [error] why the last of those failed.
     */
    data class Success(val list: DeviceList, val nowMs: Long, val removing: String? = null, val replacing: String? = null, val error: UiMessage? = null) :
        DevicesUiState {
        /** This device has no place and none is free (design/devices.html, P8): it's left out, the suggestion comes first. */
        val waiting: Boolean get() = list.full && !list.holdsPlace

        val busy: Boolean get() = removing != null || replacing != null
    }
}
