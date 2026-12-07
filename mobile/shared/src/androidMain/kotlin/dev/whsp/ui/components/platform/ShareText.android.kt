package dev.whsp.ui.components.platform

import android.content.ClipDescription
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext

// The chooser needs no anchor: it opens from the bottom of the screen.
@Composable
actual fun rememberShareText(): (text: String, anchor: Rect) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { text, _ ->
            val send = Intent(Intent.ACTION_SEND).setType(ClipDescription.MIMETYPE_TEXT_PLAIN).putExtra(Intent.EXTRA_TEXT, text)
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
