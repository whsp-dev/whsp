package dev.whsp.ui.message

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The message [id] with its [MessageViewModel]; deleting it goes back to the list. [besideList]: see [MessageScreen]. */
@Composable
fun MessageRoute(
    id: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    besideList: Boolean = false,
    viewModel: MessageViewModel = koinViewModel(key = id) { parametersOf(id) },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val back by rememberUpdatedState(onBack)
    LaunchedEffect(uiState.deleted) { if (uiState.deleted) back() }
    MessageScreen(uiState, onBack = onBack, onDelete = viewModel::onDelete, modifier = modifier, besideList = besideList)
}
