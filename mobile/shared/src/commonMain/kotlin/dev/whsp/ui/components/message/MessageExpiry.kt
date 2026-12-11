package dev.whsp.ui.components.message

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.message_expires
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * When the relay removes a message (design/LANGUAGE.md, Message expiry): an hourglass in the subtle ink and "Expires [time]" in the
 * muted one, as the web's `MessageExpiry.svelte` in a message card's footer.
 */
@Composable
fun MessageExpiry(time: String, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.one)) {
        Icon(Lucide.Hourglass, contentDescription = null, tint = colors.fgSubtle, modifier = Modifier.size(SmallIcon))
        Text(stringResource(Res.string.message_expires, time), style = WhspTheme.type.caption, color = colors.fgMuted)
    }
}
