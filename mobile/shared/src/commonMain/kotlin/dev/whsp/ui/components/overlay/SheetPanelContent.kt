package dev.whsp.ui.components.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.composeunstyled.Text
import dev.whsp.ui.components.button.IconButton
import dev.whsp.ui.components.modifier.ClearFocusOnTap
import dev.whsp.ui.components.modifier.dashedBottom
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.close
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * A bottom sheet's panel: the elevated surface under a 2 px phosphor rule, a dashed strip with its [label] and a close button,
 * then [content]. The web has no sheet (design/LANGUAGE.md, findings); this is its dialog's frame, opened from the bottom edge.
 */
@Composable
fun SheetPanelContent(
    label: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    aboveNavigationBar: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    // A sheet opens in a window of its own, which the app's ClearFocusOnTap doesn't reach.
    ClearFocusOnTap(modifier) { SheetColumn(label, onClose, aboveNavigationBar, content) }
}

@Composable
private fun SheetColumn(label: String, onClose: () -> Unit, aboveNavigationBar: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val colors = WhspTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .frame(colors.border, top = colors.accent, topWidth = WhspGeometry.accentWidth)
            .background(colors.bgElevated)
            .then(if (aboveNavigationBar) Modifier.navigationBarsPadding() else Modifier),
    ) {
        Row(
            Modifier.fillMaxWidth().dashedBottom(colors.border).padding(start = WhspTheme.spacing.four),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = WhspTheme.type.caption, color = colors.fgMuted, modifier = Modifier.weight(1f).semantics { heading() })
            IconButton(Lucide.X, label = stringResource(Res.string.close), onClick = onClose)
        }
        Column(
            Modifier.fillMaxWidth().padding(WhspTheme.spacing.four),
            verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four),
            content = content,
        )
    }
}
