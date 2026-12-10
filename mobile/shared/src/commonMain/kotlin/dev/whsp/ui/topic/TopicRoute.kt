package dev.whsp.ui.topic

import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.whsp.ui.common.DeletedHere
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.topic_example_message
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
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
    deletedHere: DeletedHere = koinInject(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.onShown()
        onStopOrDispose {}
    }
    val name = rememberTextFieldState()
    val title = rememberTextFieldState()
    val body = rememberTextFieldState()
    val example = stringResource(Res.string.topic_example_message, uiState.name)
    LaunchedEffect(name) { snapshotFlow { name.text.toString() }.drop(1).collect { viewModel.onNameEdited() } }
    val back by rememberUpdatedState(onBack)
    LaunchedEffect(uiState.deleted) {
        if (uiState.deleted) {
            deletedHere.deleted(id)
            back()
        }
    }
    // A test that went clears the sheet, as the web's form does: the next one starts fresh.
    LaunchedEffect(uiState.justSent) {
        if (uiState.justSent) {
            title.clearText()
            body.clearText()
        }
    }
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
        send = SendActions(
            title = title,
            body = body,
            onOpen = {
                if (body.text.isEmpty()) body.setTextAndPlaceCursorAtEnd(example)
                viewModel.onSend()
            },
            onPriority = viewModel::onPriority,
            onTtl = viewModel::onTtl,
            onSubmit = { viewModel.onSubmitSend(title.text.toString(), body.text.toString()) },
            onDismiss = viewModel::onDismissSend,
        ),
        modifier = modifier,
        besideList = besideList,
        newUrl = NewUrlActions(viewModel::onNewUrl, viewModel::onConfirmNewUrl, viewModel::onKeepUrl),
    )
}
