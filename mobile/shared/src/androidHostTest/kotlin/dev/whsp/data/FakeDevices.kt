package dev.whsp.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** [Devices] in memory: [held] is the account's list, what's removed and replaced is recorded, and [fails] makes every call throw. */
class FakeDevices(held: DeviceList? = null) : Devices {
    private val state = MutableStateFlow(held)
    override val list: StateFlow<DeviceList?> = state

    var server: DeviceList? = held
    var fails: Exception? = null
    val replaced = mutableListOf<String>()

    override suspend fun refresh(): DeviceList {
        fails?.let { throw it }
        return checkNotNull(server).also { state.value = it }
    }

    override suspend fun remove(id: String) {
        fails?.let { throw it }
        state.update { list -> list?.copy(devices = list.devices.filterNot { it.id == id }) }
    }

    override suspend fun replace(id: String) {
        remove(id)
        replaced += id
    }
}
