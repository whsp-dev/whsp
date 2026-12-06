package dev.whsp.ui.licence

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import dev.whsp.data.Licences
import dev.whsp.data.ThirdPartyLibrary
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
 * The licence of the library with [id], or whsp's own ([dev.whsp.data.OWN_LICENCE]) (About, docs/MOBILE.md): its own notice
 * first, then the text of each licence it comes under, read from the app's files off the main thread ([reading]); a licence with
 * no text there is linked instead.
 */
class LicenceViewModel(id: String, private val licences: Licences, private val reading: CoroutineDispatcher = Dispatchers.Default) : ViewModel() {
    private val state = MutableStateFlow(LicenceUiState())
    val uiState: StateFlow<LicenceUiState> = state.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                val library = withContext(reading) { licences.library(id) }
                state.update { it.copy(library = library, linked = library.licences.filter { library.notice == null && it.text == null }) }
                val texts = withContext(reading) { texts(library) }
                state.update { it.copy(texts = texts) }
            } catch (
                // A library that isn't listed (an old back stack after an update) or a text that won't read (a broken build) says so.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                if (e is CancellationException) throw e
                log.e(e) { "a licence doesn't read" }
                state.update { it.copy(failed = true) }
            }
        }
    }

    private suspend fun texts(library: ThirdPartyLibrary): List<LicenceText> {
        // The notice is titled with the licences it holds the text of; one beside the licences' own texts is the library's notice.
        val held = library.licences.filter { it.text == null }
        val notice = library.notice?.let { LicenceText(held.takeIf { it.isNotEmpty() }?.joinToString { it.name }, licences.text(it)) }
        val own = library.licences.filter { it.text != null }.distinctBy { it.text }.map { LicenceText(it.name, licences.text(checkNotNull(it.text))) }
        return listOfNotNull(notice) + own
    }
}

private val log = WhspLog.logger(LogTag.UI)
