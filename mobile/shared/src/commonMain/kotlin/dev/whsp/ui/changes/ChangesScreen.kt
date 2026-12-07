package dev.whsp.ui.changes

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.formatDate
import dev.whsp.ui.components.changes.ReleaseCard
import dev.whsp.ui.components.feedback.EmptyState
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.components.text.Footnote
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.changes_empty_body
import dev.whsp.ui.resources.changes_empty_title
import dev.whsp.ui.resources.changes_footnote
import dev.whsp.ui.resources.changes_intro
import dev.whsp.ui.resources.changes_title
import org.jetbrains.compose.resources.stringResource

/** What's new (design/changelog.md): each release of the app as a card, newest first, then where the list comes from. */
@Composable
fun ChangesScreen(uiState: ChangesUiState, onBack: () -> Unit, modifier: Modifier = Modifier) {
    ScreenColumn(modifier) {
        BackBar(onBack)
        PageHeading(stringResource(Res.string.changes_title), description = stringResource(Res.string.changes_intro))
        if (uiState.releases.isEmpty()) {
            EmptyState(stringResource(Res.string.changes_empty_title), text = stringResource(Res.string.changes_empty_body))
        }
        uiState.releases.forEach { release ->
            ReleaseCard(release, date = formatDate(dayMs(release.date)), unseen = release.version in uiState.unseen)
        }
        Footnote(stringResource(Res.string.changes_footnote), icon = Lucide.Lock)
    }
}

private const val DAY_MS = 86_400_000L

/** Noon UTC on [date] (`YYYY-MM-DD`), so the phone's zone shows that same day whatever it is. */
internal fun dayMs(date: String): Long {
    val (year, month, day) = date.split('-').map { it.toInt() }
    // Days from 1970-01-01 to a civil date (Howard Hinnant's days_from_civil).
    val y = if (month <= 2) year - 1 else year
    val era = (if (y >= 0) y else y - 399) / 400
    val yearOfEra = y - era * 400
    val dayOfYear = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    val days = era * 146_097L + dayOfEra - 719_468
    return days * DAY_MS + DAY_MS / 2
}
