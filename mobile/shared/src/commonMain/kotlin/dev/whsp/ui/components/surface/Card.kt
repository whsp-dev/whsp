package dev.whsp.ui.components.surface

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.dashedBottom
import dev.whsp.ui.components.modifier.dashedTop
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme

/**
 * The hairline frame (`Panel.svelte`): a 1 px border with a 2 px top rule, phosphor when [active] (the default) and the strong
 * hairline at rest, then a dashed strip naming what's inside ([label], with [meta] at its end), the body (inset unless not
 * [padded], for rows that run edge to edge), and an optional [footer] behind a dashed divider. The strip is decoration unless
 * [labelled], when it names the card for screen readers too. [warning] draws the top rule amber instead (no room left), and
 * [metaLead] puts something before [meta]: a lock, the pips of a count.
 */
@Composable
fun Card(
    label: String,
    modifier: Modifier = Modifier,
    meta: String? = null,
    active: Boolean = true,
    labelled: Boolean = false,
    padded: Boolean = true,
    warning: Boolean = false,
    metaLead: (@Composable () -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = WhspTheme.colors
    val spacing = WhspTheme.spacing
    Column(
        modifier
            .frame(
                color = colors.border,
                top = when {
                    warning -> colors.warning
                    active -> colors.accent
                    else -> colors.borderStrong
                },
                topWidth = WhspGeometry.accentWidth,
            ).background(colors.bgSurface),
    ) {
        FlowRow(
            modifier =
            Modifier
                .fillMaxWidth()
                .dashedBottom(colors.border)
                .padding(horizontal = spacing.four, vertical = spacing.two)
                .then(if (labelled) Modifier.semantics { heading() } else Modifier.clearAndSetSemantics { }),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(spacing.one),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = WhspTheme.type.caption,
                color = colors.fgMuted,
                modifier = if (meta != null) Modifier.padding(end = spacing.three) else Modifier,
            )
            if (meta != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.two), verticalAlignment = Alignment.CenterVertically) {
                    metaLead?.invoke()
                    Text(meta, style = WhspTheme.type.caption, color = colors.fgQuiet)
                }
            }
        }
        Column(Modifier.fillMaxWidth().then(if (padded) Modifier.padding(spacing.four) else Modifier), content = content)
        if (footer != null) {
            Column(Modifier.fillMaxWidth().dashedTop(colors.border), content = footer)
        }
    }
}
