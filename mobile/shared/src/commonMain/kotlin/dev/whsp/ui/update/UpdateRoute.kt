package dev.whsp.ui.update

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel

/** Update whsp with its [UpdateViewModel]. */
@Composable
fun UpdateRoute(modifier: Modifier = Modifier, viewModel: UpdateViewModel = koinViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    UpdateScreen(uiState = uiState, onUpdate = viewModel::onUpdate, modifier = modifier)
}
