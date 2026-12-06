package dev.whsp.ui.about

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel

/** About with its [AboutViewModel]; a library opens its licence's text ([onLibrary], with the library's id). */
@Composable
fun AboutRoute(onBack: () -> Unit, onLibrary: (String) -> Unit, modifier: Modifier = Modifier, viewModel: AboutViewModel = koinViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    AboutScreen(uiState, onBack = onBack, onLibrary = onLibrary, modifier = modifier)
}
