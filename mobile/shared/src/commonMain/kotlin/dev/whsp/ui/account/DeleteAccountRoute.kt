package dev.whsp.ui.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.whsp.data.AppConfig
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Deleting the account with its [DeleteAccountViewModel]; what's deleted and what's kept opens the site's page in a Custom Tab. */
@Composable
fun DeleteAccountRoute(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: DeleteAccountViewModel = koinViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val config = koinInject<AppConfig>()
    val uri = LocalUriHandler.current
    DeleteAccountScreen(
        uiState = uiState,
        onBack = onBack,
        onDelete = viewModel::onDelete,
        onReadMore = { uri.openUri(config.server.http + DELETE_ACCOUNT_PATH) },
        modifier = modifier,
    )
}

/** The site's page on what deleting an account removes and what backups keep, which the store listings link too. */
private const val DELETE_ACCOUNT_PATH = "/delete-account"
