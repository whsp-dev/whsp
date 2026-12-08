package dev.whsp.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.push_update
import dev.whsp.ui.resources.update_title
import org.jetbrains.compose.resources.getString

/**
 * [Notifier] on Android: each [MessageChannel] as a notification channel, at the importance it's given here. One notification per message,
 * tagged with its id; a tap opens it through [open], the app's intent for a message id (null: the app, as it was). [smallIcon] is the app's mark. A notification
 * comes down by itself when its message expires, by the server's time ([now]), even with the app's process gone (docs/PROTOCOL.md
 * §3, Sync, Expiry on the client).
 */
class AndroidNotifier(private val context: Context, private val smallIcon: Int, private val now: () -> Long, private val open: (String?) -> Intent) : Notifier {
    private val manager = NotificationManagerCompat.from(context)

    override suspend fun show(message: OpenedMessage, topicName: String) {
        if (!allowed()) return
        val left = message.relay.expiresAtMs?.let { it - now() }
        if (left != null && left <= 0) return
        val channel = MessageChannel.of(message.relay.priority)
        refreshChannels()
        val body = message.payload.body
        val title = message.payload.title
        val tap = PendingIntent.getActivity(
            context,
            message.id.hashCode(),
            open(message.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, channel.name)
            .setSmallIcon(smallIcon)
            .setContentTitle(title ?: topicName)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            // The topic by the app's name, unless it's the title already.
            .setSubText(topicName.takeIf { title != null })
            .setWhen(message.relay.createdAtMs)
            .setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(tap)
            .setAutoCancel(true)
            // Posted again (a push and the socket both bringing it), it replaces the one shown without sounding twice.
            .setOnlyAlertOnce(true)
            .apply { if (left != null) setTimeoutAfter(left) }
            .build()
        // Checked in allowed(); lint can't follow it there.
        @Suppress("MissingPermission")
        manager.notify(message.id, NOTIFICATION_ID, notification)
    }

    override suspend fun showUpdate() {
        if (!allowed()) return
        refreshChannels()
        val text = getString(Res.string.push_update)
        val tap = PendingIntent.getActivity(context, UPDATE_TAG.hashCode(), open(null), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, MessageChannel.Default.name)
            .setSmallIcon(smallIcon)
            .setContentTitle(getString(Res.string.update_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(tap)
            .setAutoCancel(true)
            // One, replaced with each push: it sounds the first time only.
            .setOnlyAlertOnce(true)
            .build()
        // Checked in allowed(); lint can't follow it there.
        @Suppress("MissingPermission")
        manager.notify(UPDATE_TAG, NOTIFICATION_ID, notification)
    }

    override fun cancel(ids: Collection<String>) {
        ids.forEach { manager.cancel(it, NOTIFICATION_ID) }
    }

    private fun allowed(): Boolean {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && manager.areNotificationsEnabled()
    }

    /** Creates or renames the notification channels in the current locale; the system keeps the person's choices for each channel. */
    suspend fun refreshChannels() {
        val channels = MessageChannel.entries.map { NotificationChannel(it.name, getString(it.label), it.importance) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(channels)
    }

    /** Android's importance for each channel: how far it may interrupt. */
    private val MessageChannel.importance: Int
        get() = when (this) {
            MessageChannel.Max, MessageChannel.High -> NotificationManager.IMPORTANCE_HIGH
            MessageChannel.Default -> NotificationManager.IMPORTANCE_DEFAULT
            MessageChannel.Low -> NotificationManager.IMPORTANCE_LOW
            MessageChannel.Min -> NotificationManager.IMPORTANCE_MIN
        }

    private companion object {
        // Messages are told apart by their tag, the message id.
        const val NOTIFICATION_ID = 1

        /** The Update whsp notification's tag: never a message id, so it's always the one replaced. */
        const val UPDATE_TAG = "whsp_update"
    }
}
