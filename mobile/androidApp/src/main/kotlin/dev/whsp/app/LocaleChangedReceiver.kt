package dev.whsp.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.whsp.data.AndroidNotifier
import kotlinx.coroutines.CoroutineScope
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Updates notification channel names when the system or per-app language changes (docs/MOBILE.md, A6). */
class LocaleChangedReceiver :
    BroadcastReceiver(),
    KoinComponent {
    private val notifier: AndroidNotifier by inject()
    private val scope: CoroutineScope by inject()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_LOCALE_CHANGED) return
        val pending = goAsync()
        refreshChannelsIn(scope, notifier).invokeOnCompletion { pending.finish() }
    }
}
