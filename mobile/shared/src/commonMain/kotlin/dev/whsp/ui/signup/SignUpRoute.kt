package dev.whsp.ui.signup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import org.koin.compose.viewmodel.koinViewModel

/** Sign-up with its [SignUpViewModel]; [onSignIn] goes back to sign-in. */
@Composable
fun SignUpRoute(onSignIn: () -> Unit, modifier: Modifier = Modifier, viewModel: SignUpViewModel = koinViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // The human check's web view waits for the screen to finish sliding in: building one is heavy enough to stall the slide.
    val transition = LocalNavAnimatedContentScope.current.transition
    var settled by remember { mutableStateOf(false) }
    if (!transition.isRunning) settled = true
    SignUpScreen(
        uiState = uiState,
        humanCheckShown = settled,
        onSubmit = viewModel::onSubmit,
        onHumanCheck = viewModel::onHumanCheck,
        onRetry = viewModel::load,
        onSignIn = onSignIn,
        modifier = modifier,
    )
}
