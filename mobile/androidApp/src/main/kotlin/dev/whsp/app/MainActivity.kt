package dev.whsp.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.whsp.ui.app.OpenRequests
import dev.whsp.ui.app.WhspApp
import org.koin.android.ext.android.inject

// The app. Debug builds also have CatalogueActivity (src/debug), the component catalogue, in the app icon's long-press menu.
class MainActivity : ComponentActivity() {
    private val requests: OpenRequests by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Clear bars from the first frame; WhspApp sets their icons for the theme picked in Settings.
        enableEdgeToEdge()
        // A notification's tap, unless this is the activity coming back with its saved state (it opened the message then).
        if (savedInstanceState == null) opened(intent)
        setContent { WhspApp() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opened(intent)
    }

    private fun opened(intent: Intent) {
        if (intent.action != ACTION_OPEN_MESSAGE) return
        intent.getStringExtra(EXTRA_MESSAGE_ID)?.let(requests::open)
    }
}
