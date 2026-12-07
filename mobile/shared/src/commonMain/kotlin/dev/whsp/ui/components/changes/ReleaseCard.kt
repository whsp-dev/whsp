package dev.whsp.ui.components.changes

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.whsp.ui.changes.Release
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.changes_release_unseen
import org.jetbrains.compose.resources.stringResource

/**
 * One release on What's new, as the web's ReleasePanel: its version and [date] (as the phone writes it) in the strip, then its
 * changes. [unseen]: a release this phone hadn't shown, which lights the rule and says so.
 */
@Composable
fun ReleaseCard(release: Release, date: String, modifier: Modifier = Modifier, unseen: Boolean = false) {
    val meta = if (unseen) stringResource(Res.string.changes_release_unseen, date) else date
    Card(label = release.version, meta = meta, active = unseen, labelled = true, modifier = modifier) {
        ChangeList(release.changes)
    }
}
