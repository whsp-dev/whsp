package dev.whsp.data

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.LocaleList
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.app_name
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.getString
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AndroidNotifierTest {
    @Test
    fun `refresh channels creates every message channel with its current locale label`() = runTest {
        withLocale(Locale.UK) {
            val context = RuntimeEnvironment.getApplication()
            val manager = context.getSystemService(NotificationManager::class.java)
            val notifier = AndroidNotifier(context, smallIcon = 0, now = { 0L }) { Intent() }

            // Touch the generated Res class once so Compose resources are initialised in the test environment.
            assertEquals("whsp", getString(Res.string.app_name))
            notifier.refreshChannels()

            MessageChannel.entries.forEach { channel ->
                val actual = manager.getNotificationChannel(channel.name)
                assertNotNull(actual, "Missing notification channel ${channel.name}")
                assertEquals(getString(channel.label), actual.name.toString())
            }
        }
    }

    @Test
    fun `refresh channels updates existing channel names when the locale changes`() = runTest {
        withLocale(Locale.UK) {
            val context = RuntimeEnvironment.getApplication()
            val manager = context.getSystemService(NotificationManager::class.java)
            val staleChannels = MessageChannel.entries.map {
                android.app.NotificationChannel(it.name, "Old ${it.name}", NotificationManager.IMPORTANCE_DEFAULT)
            }
            manager.createNotificationChannels(staleChannels)

            val notifier = AndroidNotifier(context, smallIcon = 0, now = { 0L }) { Intent() }
            notifier.refreshChannels()

            MessageChannel.entries.forEach { channel ->
                val actual = manager.getNotificationChannel(channel.name)
                assertNotNull(actual, "Missing notification channel ${channel.name}")
                assertEquals(getString(channel.label), actual.name.toString())
            }
        }
    }

    @Test
    fun `refresh channels switches existing channel names to german when the locale is german`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val manager = context.getSystemService(NotificationManager::class.java)
        val notifier = AndroidNotifier(context, smallIcon = 0, now = { 0L }) { Intent() }

        withLocale(Locale.UK, qualifier = "en-rGB") {
            assertEquals("whsp", getString(Res.string.app_name))
            notifier.refreshChannels()
            assertEquals("Max priority", manager.getNotificationChannel(MessageChannel.Max.name)?.name?.toString())
        }

        withLocale(Locale.GERMAN, qualifier = "de") {
            notifier.refreshChannels()
            val expectedGerman = mapOf(
                MessageChannel.Max to "Maximale Priorität",
                MessageChannel.High to "Hohe Priorität",
                MessageChannel.Default to "Normale Priorität",
                MessageChannel.Low to "Niedrige Priorität",
                MessageChannel.Min to "Minimale Priorität",
            )
            MessageChannel.entries.forEach { channel ->
                val actual = manager.getNotificationChannel(channel.name)
                assertNotNull(actual, "Missing notification channel ${channel.name}")
                assertEquals(expectedGerman.getValue(channel), actual.name.toString())
                assertEquals(getString(channel.label), actual.name.toString())
            }
        }
    }

    @Test
    fun `the update notification is one replaced with each push`() = runTest {
        withLocale(Locale.UK) {
            val context = RuntimeEnvironment.getApplication()
            shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
            val manager = context.getSystemService(NotificationManager::class.java)
            val notifier = AndroidNotifier(context, smallIcon = android.R.drawable.ic_dialog_info, now = { 0L }) { Intent() }
            notifier.showUpdate()
            notifier.showUpdate()
            val shown = manager.activeNotifications.single()
            assertEquals("Update whsp", shown.notification.extras.getString(Notification.EXTRA_TITLE))
            assertEquals("Update whsp to read new messages.", shown.notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        }
    }

    private suspend fun withLocale(locale: Locale, qualifier: String? = null, block: suspend () -> Unit) {
        val previousLocale = Locale.getDefault()
        val previousLocaleList = LocaleList.getDefault()
        try {
            if (qualifier != null) RuntimeEnvironment.setQualifiers(qualifier)
            Locale.setDefault(locale)
            LocaleList.setDefault(LocaleList(locale))
            block()
        } finally {
            LocaleList.setDefault(previousLocaleList)
            Locale.setDefault(previousLocale)
        }
    }
}
