package dev.whsp.ui.components.changes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.changes.Change
import dev.whsp.ui.components.modifier.dashedTop
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/** Changes one under another, each its kind over its sentence, with a dashed hairline between them: a release's, or the pop-up's. */
@Composable
fun ChangeList(changes: List<Change>, modifier: Modifier = Modifier) {
    val spacing = WhspTheme.spacing
    Column(modifier.fillMaxWidth()) {
        changes.forEachIndexed { index, change ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (index > 0) Modifier.dashedTop(WhspTheme.colors.border) else Modifier)
                    .padding(top = if (index > 0) spacing.three else 0.dp, bottom = if (index < changes.lastIndex) spacing.three else 0.dp),
                verticalArrangement = Arrangement.spacedBy(spacing.oneHalf),
                horizontalAlignment = Alignment.Start,
            ) {
                ChangeKindTag(change.kind)
                Text(stringResource(change.text), style = WhspTheme.type.sentence, color = WhspTheme.colors.fgPrimary)
            }
        }
    }
}
