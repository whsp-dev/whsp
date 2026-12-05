package dev.whsp.ui.about

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel

/** About with its [AboutViewModel]; a licence opens its text in a Custom Tab. */
@Composable
fun AboutRoute(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: AboutViewModel = koinViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    AboutScreen(uiState, onBack = onBack, onLicence = uri::openUri, modifier = modifier)
}
