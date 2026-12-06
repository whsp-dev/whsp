package dev.whsp.ui.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import dev.whsp.data.AppConfig
import dev.whsp.data.LicenceSource
import dev.whsp.data.parseLicences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * About (docs/MOBILE.md, A7): what the build says, and the licences the build listed from the app's dependencies, read once and
 * parsed off the main thread ([parsing]).
 */
class AboutViewModel(config: AppConfig, private val source: LicenceSource, private val parsing: CoroutineDispatcher = Dispatchers.Default) : ViewModel() {
    private val state = MutableStateFlow(AboutUiState(config.version, config.buildId))
    val uiState: StateFlow<AboutUiState> = state.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                val libraries = withContext(parsing) { parseLicences(source.read()) }
                state.update { it.copy(libraries = libraries) }
            } catch (
                // A list that won't read (a broken build) leaves About's other parts showing, with a sentence in its place.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                if (e is CancellationException) throw e
                log.e(e) { "the licences don't read" }
                state.update { it.copy(failed = true) }
            }
        }
    }
}

private val log = WhspLog.logger(LogTag.UI)
