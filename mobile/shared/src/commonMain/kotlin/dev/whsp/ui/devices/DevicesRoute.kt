package dev.whsp.ui.devices

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel

/** The account's devices with their [DevicesViewModel]. */
@Composable
fun DevicesRoute(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: DevicesViewModel = koinViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    DevicesScreen(
        uiState = uiState,
        onBack = onBack,
        onRemove = viewModel::onRemove,
        onReplace = viewModel::onReplace,
        onRetry = viewModel::onRetry,
        onKeep = viewModel::onKeep,
        onAsk = viewModel::onAsk,
        modifier = modifier,
    )
}
