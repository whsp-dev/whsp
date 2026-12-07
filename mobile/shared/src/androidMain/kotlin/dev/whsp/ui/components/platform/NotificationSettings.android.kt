package dev.whsp.ui.components.platform

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

private class AndroidNotificationSettings(private val context: Context) : NotificationSettings {
    override var enabled: Boolean? by mutableStateOf(read())

    // Android can; Calf's rationale says whether it still will.
    override val asksAgain = true

    fun refresh() {
        enabled = read()
    }

    private fun read(): Boolean = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    override fun open() {
        val intent =
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

@Composable
actual fun rememberNotificationSettings(): NotificationSettings {
    val context = LocalContext.current
    val settings = remember(context) { AndroidNotificationSettings(context) }
    // Back from the system's settings, the switch may have moved.
    LifecycleResumeEffect(settings) {
        settings.refresh()
        onPauseOrDispose { }
    }
    return settings
}
