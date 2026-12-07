package dev.whsp.ui.components.text

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.dashedTop
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.theme.WhspTheme

private val LockIcon = 14.dp

/**
 * The line at the foot of a page that says what stays sealed and where it was opened ([text]): a small lock, a caption, over a
 * dashed rule (a message's page, the topics list).
 */
@Composable
fun SealedNote(text: String, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    Row(
        modifier.fillMaxWidth().dashedTop(colors.border).padding(top = WhspTheme.spacing.four),
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two),
    ) {
        Icon(Lucide.Lock, contentDescription = null, tint = colors.fgSubtle, modifier = Modifier.padding(top = 1.dp).size(LockIcon))
        Text(text, style = WhspTheme.type.caption, color = colors.fgMuted)
    }
}
