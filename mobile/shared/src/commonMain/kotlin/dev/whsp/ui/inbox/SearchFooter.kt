package dev.whsp.ui.inbox

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.composeunstyled.Text
import dev.whsp.ui.common.formatDay
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonSize
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.feedback.Busy
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.inbox_matches
import dev.whsp.ui.resources.inbox_messages_searched
import dev.whsp.ui.resources.inbox_search_done
import dev.whsp.ui.resources.inbox_search_older
import dev.whsp.ui.resources.inbox_search_partial
import dev.whsp.ui.resources.inbox_search_paused
import dev.whsp.ui.resources.inbox_search_running
import dev.whsp.ui.resources.inbox_search_running_back_to
import dev.whsp.ui.resources.inbox_search_stop
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** How far the search has looked: running with a way to stop it, or what it found, with a way to look further when it stopped or paused. */
@Composable
internal fun SearchFooter(uiState: InboxUiState, onStop: () -> Unit, onResume: () -> Unit, modifier: Modifier = Modifier) {
    val progress = uiState.search ?: return
    val searched = pluralStringResource(Res.plurals.inbox_messages_searched, progress.searched, progress.searched)
    // The sentence ends with it, and its full stop is enough after an abbreviated month ("3. Dez.").
    val date = progress.oldestMs?.let(::formatDay)?.removeSuffix(".")
    val running = progress.state == SearchState.Running
    Column(modifier, verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
        if (running) {
            Busy(
                if (date == null) {
                    stringResource(Res.string.inbox_search_running, searched)
                } else {
                    stringResource(Res.string.inbox_search_running_back_to, searched, date)
                },
            )
        } else {
            val found = pluralStringResource(Res.plurals.inbox_matches, uiState.rows.size, uiState.rows.size)
            val result =
                when {
                    progress.state == SearchState.Done -> stringResource(Res.string.inbox_search_done, found, searched)
                    date != null -> stringResource(Res.string.inbox_search_partial, found, searched, date)
                    // Stopped before it looked at anything: the empty list says so.
                    else -> null
                }
            val paused = if (progress.state == SearchState.Paused) stringResource(Res.string.inbox_search_paused) else null
            listOfNotNull(result, paused).forEach {
                Text(
                    it,
                    style = WhspTheme.type.caption,
                    color = WhspTheme.colors.fgMuted,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        // One button that changes what it does, so focus stays on it.
        if (progress.state != SearchState.Done) {
            Button(
                stringResource(if (running) Res.string.inbox_search_stop else Res.string.inbox_search_older),
                onClick = if (running) onStop else onResume,
                variant = ButtonVariant.Secondary,
                size = ButtonSize.Sm,
                icon = if (running) Lucide.Square else Lucide.Search,
            )
        }
    }
}
