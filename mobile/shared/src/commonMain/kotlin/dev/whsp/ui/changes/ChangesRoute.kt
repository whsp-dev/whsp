package dev.whsp.ui.changes

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.koin.compose.viewmodel.koinViewModel

/** What's new with its [ChangesViewModel], opened from Settings or the pop-up. */
@Composable
fun ChangesRoute(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: ChangesViewModel = koinViewModel()) {
    ChangesScreen(viewModel.uiState, onBack = onBack, modifier = modifier)
}
