package dev.whsp.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.whsp.ui.app.WhspApp

// The app. Debug builds also have CatalogueActivity (src/debug), a second launcher icon for the component catalogue.
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Clear bars from the first frame; WhspApp sets their icons for the theme picked in Settings.
        enableEdgeToEdge()
        setContent { WhspApp() }
    }
}
