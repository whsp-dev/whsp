package dev.whsp.ui.recovery

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel

/** The recovery key step with its [RecoveryKeyViewModel]. */
@Composable
fun RecoveryKeyRoute(modifier: Modifier = Modifier, viewModel: RecoveryKeyViewModel = koinViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    RecoveryKeyScreen(uiState = uiState, onConfirm = viewModel::onConfirm, modifier = modifier)
}
