package dev.whsp.ui.components.message

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.modifier.dashedFrame
import dev.whsp.ui.components.text.TextLink
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.message_action_unsafe
import dev.whsp.ui.resources.message_open_link
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * A message's link and its sender's actions, on its page: the link first, underlined, then each action as a full-width outline
 * button. Only http and https open; anything else is shown as text in a dashed box, never followed.
 */
@Composable
internal fun MessageLinks(clickUrl: String?, actions: List<MessageAction>, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    val type = WhspTheme.type
    val uri = LocalUriHandler.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
        if (clickUrl != null) {
            if (isSafeLink(clickUrl)) {
                Row(
                    Modifier.clickable(role = Role.Button, onClickLabel = stringResource(Res.string.message_open_link)) { uri.openUri(clickUrl) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.one),
                ) {
                    Icon(Lucide.ExternalLink, contentDescription = null, tint = colors.fgPrimary, modifier = Modifier.size(SmallIcon))
                    TextLink(clickUrl)
                }
            } else {
                Text(clickUrl, style = type.caption, color = colors.fgMuted)
            }
        }
        actions.forEach { action ->
            if (isSafeLink(action.url)) {
                Button(
                    text = action.label,
                    onClick = { uri.openUri(action.url) },
                    variant = ButtonVariant.Secondary,
                    icon = Lucide.ExternalLink,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    stringResource(Res.string.message_action_unsafe, action.label, action.url),
                    style = type.caption,
                    color = colors.fgMuted,
                    modifier = Modifier.dashedFrame(colors.border).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}
