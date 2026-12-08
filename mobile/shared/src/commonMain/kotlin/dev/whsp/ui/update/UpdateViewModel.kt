package dev.whsp.ui.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.data.AppConfig
import dev.whsp.data.AppUpdate
import dev.whsp.data.Updater
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Update whsp: what [update] says this app needs, and the [updater]'s page, opened by the one button. */
class UpdateViewModel(update: AppUpdate, private val updater: Updater, config: AppConfig) : ViewModel() {
    private val base = UpdateUiState(server = config.server.http.substringAfter("://"), version = config.version, source = updater.source)

    val uiState: StateFlow<UpdateUiState> =
        update.need.map { base.copy(need = it) }.stateIn(viewModelScope, SharingStarted.Eagerly, base.copy(need = update.need.value))

    fun onUpdate() = updater.open()
}
