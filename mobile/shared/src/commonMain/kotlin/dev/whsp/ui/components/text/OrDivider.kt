package dev.whsp.ui.components.text

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.or
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * "or" between two hairlines (the web inbox's line above its terminal panel): two ways to do the same thing, one above it and one
 * below, so the second doesn't read as a step after the first. Hidden from screen readers, as each way names itself.
 */
@Composable
fun OrDivider(modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).height(1.dp).background(colors.border))
        Text(stringResource(Res.string.or), style = WhspTheme.type.caption, color = colors.fgMuted)
        Box(Modifier.weight(1f).height(1.dp).background(colors.border))
    }
}
