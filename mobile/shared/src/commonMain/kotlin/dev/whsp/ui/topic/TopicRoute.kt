package dev.whsp.ui.topic

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.drop
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Topic [id] with its [TopicViewModel]; once it's deleted here, the screen closes. */
@Composable
fun TopicRoute(
    id: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    besideList: Boolean = false,
    viewModel: TopicViewModel = koinViewModel(key = id) { parametersOf(id) },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val name = rememberTextFieldState()
    LaunchedEffect(name) { snapshotFlow { name.text.toString() }.drop(1).collect { viewModel.onNameEdited() } }
    val back by rememberUpdatedState(onBack)
    LaunchedEffect(uiState.deleted) { if (uiState.deleted) back() }
    TopicScreen(
        uiState = uiState,
        name = name,
        onBack = onBack,
        onMute = viewModel::onMute,
        onRename = {
            name.setTextAndPlaceCursorAtEnd(uiState.name)
            viewModel.onRename()
        },
        onSubmitRename = { viewModel.onSubmitRename(name.text.toString()) },
        onDismissRename = viewModel::onDismissRename,
        onDelete = viewModel::onDelete,
        onConfirmDelete = viewModel::onConfirmDelete,
        onKeep = viewModel::onKeep,
        modifier = modifier,
        besideList = besideList,
    )
}
