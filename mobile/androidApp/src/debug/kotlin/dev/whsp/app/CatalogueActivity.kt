package dev.whsp.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.whsp.ui.catalogue.CatalogueRoute

// The component catalogue (design/LANGUAGE.md, Components), in debug builds only and in a task of its own, so it stays
// at hand beside the app while the app is built: every component in both themes, to check one against its web twin.
class CatalogueActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CatalogueRoute() }
    }
}
