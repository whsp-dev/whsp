package dev.whsp.ui.topics

import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.whsp.ui.common.DeletedHere
import dev.whsp.ui.common.rememberListFocus
import kotlinx.coroutines.flow.drop
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Topics with its [TopicsViewModel]. [startAdding] opens the Add sheet as it first shows (the inbox's Add topic); [selected] is the
 * topic open beside it on a wide window, if any, and [onOpenNew] is given a topic once it's added, to open it there.
 */
@Composable
fun TopicsRoute(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    startAdding: Boolean = false,
    selected: String? = null,
    onOpenNew: (String) -> Unit = {},
    viewModel: TopicsViewModel = koinViewModel { parametersOf(startAdding) },
    deletedHere: DeletedHere = koinInject(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.onShown()
        onStopOrDispose {}
    }
    val name = rememberTextFieldState()
    LaunchedEffect(name) { snapshotFlow { name.text.toString() }.drop(1).collect { viewModel.onNameEdited() } }
    // A topic added: the next Add starts from an empty name.
    LaunchedEffect(uiState.adding) { if (!uiState.adding && !uiState.busy) name.clearText() }
    val openNew by rememberUpdatedState(onOpenNew)
    LaunchedEffect(uiState.added) {
        uiState.added?.let {
            openNew(it)
            viewModel.onAddedOpened()
        }
    }
    TopicsScreen(
        uiState = uiState,
        focus = rememberListFocus(uiState.topics.map { it.id }, deletedHere),
        name = name,
        onBack = onBack,
        onOpen = onOpen,
        onAdd = viewModel::onAdd,
        onSubmit = { viewModel.onSubmit(name.text.toString()) },
        onDismissAdd = viewModel::onDismissAdd,
        modifier = modifier,
        selected = selected,
        onWay = viewModel::onWay,
    )
}
