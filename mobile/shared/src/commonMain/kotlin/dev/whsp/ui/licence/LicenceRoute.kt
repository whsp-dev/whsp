package dev.whsp.ui.licence

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The licence of the library with [id] (or whsp's own), with its [LicenceViewModel]; a licence the app has no text of opens its link in the browser. */
@Composable
fun LicenceRoute(id: String, onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: LicenceViewModel = koinViewModel(key = id) { parametersOf(id) }) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    LicenceScreen(uiState, onBack = onBack, onLink = uri::openUri, modifier = modifier)
}
