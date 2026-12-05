package dev.whsp.ui.signin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.whsp.data.AppConfig
import dev.whsp.ui.components.platform.PrepareHumanCheck
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Sign-in with its [SignInViewModel]; [onCreateAccount] goes to sign-up. Forgot password opens the web's recovery in a Custom Tab. */
@Composable
fun SignInRoute(onCreateAccount: () -> Unit, modifier: Modifier = Modifier, viewModel: SignInViewModel = koinViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Sign-up is a tap away: start its human check's web engine now, so that screen doesn't stall on it.
    PrepareHumanCheck()
    val config = koinInject<AppConfig>()
    val uri = LocalUriHandler.current
    SignInScreen(
        uiState = uiState,
        onSubmit = viewModel::onSubmit,
        onCreateAccount = onCreateAccount,
        onSwitchAccount = viewModel::onSwitchAccount,
        onForgotPassword = { uri.openUri(config.server.http + RECOVER_PATH) },
        modifier = modifier,
    )
}

/** The web app's recovery, until the app has its own (docs/MOBILE.md, Later). */
private const val RECOVER_PATH = "/app/recover"
