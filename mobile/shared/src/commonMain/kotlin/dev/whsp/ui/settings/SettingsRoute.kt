package dev.whsp.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.whsp.ui.components.platform.rememberNotificationSettings
import org.koin.compose.viewmodel.koinViewModel

/** Settings with its [SettingsViewModel]; notifications open the system's own settings for the app. */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onAbout: () -> Unit,
    onChanges: () -> Unit,
    onDeleteAccount: () -> Unit,
    onDevices: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.onShown()
        onStopOrDispose {}
    }
    val notifications = rememberNotificationSettings()
    SettingsScreen(
        uiState = uiState,
        notificationsOn = notifications.enabled,
        onBack = onBack,
        onTheme = viewModel::onTheme,
        onNotifications = notifications::open,
        onAbout = onAbout,
        onChanges = onChanges,
        onLock = viewModel::onLock,
        onSignOut = viewModel::onSignOut,
        onDeleteAccount = onDeleteAccount,
        modifier = modifier,
        onDevices = onDevices,
        onReplace = viewModel::onReplace,
    )
}
