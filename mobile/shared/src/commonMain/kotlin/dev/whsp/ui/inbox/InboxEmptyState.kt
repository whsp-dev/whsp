package dev.whsp.ui.inbox

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonSize
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.feedback.EmptyState
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.inbox_all_muted_body
import dev.whsp.ui.resources.inbox_all_muted_title
import dev.whsp.ui.resources.inbox_empty_body
import dev.whsp.ui.resources.inbox_empty_title
import dev.whsp.ui.resources.inbox_empty_title_priority
import dev.whsp.ui.resources.inbox_empty_title_topic
import dev.whsp.ui.resources.inbox_empty_title_topic_priority
import dev.whsp.ui.resources.inbox_no_topics_body
import dev.whsp.ui.resources.inbox_no_topics_title
import dev.whsp.ui.resources.inbox_nothing_unread_body
import dev.whsp.ui.resources.inbox_nothing_unread_title
import dev.whsp.ui.resources.inbox_open_topics
import dev.whsp.ui.resources.inbox_search_empty_done
import dev.whsp.ui.resources.inbox_search_empty_partial
import dev.whsp.ui.resources.inbox_search_empty_title
import dev.whsp.ui.resources.priority_high
import dev.whsp.ui.resources.topics_add
import org.jetbrains.compose.resources.stringResource

/**
 * What the inbox says with nothing to show (docs/MOBILE.md: empty states teach): where messages come from, and the way to Topics,
 * where a topic is added ([onTopics] with add true opens its sheet) and a test is sent.
 */
@Composable
internal fun InboxEmptyState(uiState: InboxUiState, onTopics: (add: Boolean) -> Unit, modifier: Modifier = Modifier) {
    when (uiState.empty) {
        InboxEmpty.NoTopics ->
            EmptyState(stringResource(Res.string.inbox_no_topics_title), modifier, stringResource(Res.string.inbox_no_topics_body)) {
                TopicsButton(stringResource(Res.string.topics_add), Lucide.Plus) { onTopics(true) }
            }
        InboxEmpty.AllMuted ->
            EmptyState(stringResource(Res.string.inbox_all_muted_title), modifier, stringResource(Res.string.inbox_all_muted_body)) {
                TopicsButton(stringResource(Res.string.inbox_open_topics)) { onTopics(false) }
            }
        InboxEmpty.NothingUnread ->
            EmptyState(stringResource(Res.string.inbox_nothing_unread_title), modifier, stringResource(Res.string.inbox_nothing_unread_body))
        InboxEmpty.NoMatches -> {
            val done = uiState.search?.state == SearchState.Done
            EmptyState(
                stringResource(Res.string.inbox_search_empty_title, uiState.query.trim()),
                modifier,
                stringResource(if (done) Res.string.inbox_search_empty_done else Res.string.inbox_search_empty_partial),
            )
        }
        InboxEmpty.NoMessages ->
            EmptyState(emptyTitle(uiState), modifier, stringResource(Res.string.inbox_empty_body)) {
                TopicsButton(stringResource(Res.string.inbox_open_topics)) { onTopics(false) }
            }
        null -> Unit
    }
}

/** An empty state's way on: outlined, as every empty state's button is. */
@Composable
private fun TopicsButton(text: String, icon: ImageVector? = null, onClick: () -> Unit) {
    Button(text, onClick = onClick, variant = ButtonVariant.Secondary, size = ButtonSize.Sm, icon = icon)
}

/** The empty list's heading: what it shows, by topic and priority. */
@Composable
private fun emptyTitle(uiState: InboxUiState): String {
    val topic = uiState.topicName
    val high = stringResource(Res.string.priority_high)
    return when {
        topic != null && uiState.filter.highOnly -> stringResource(Res.string.inbox_empty_title_topic_priority, topic, high)
        topic != null -> stringResource(Res.string.inbox_empty_title_topic, topic)
        uiState.filter.highOnly -> stringResource(Res.string.inbox_empty_title_priority, high)
        else -> stringResource(Res.string.inbox_empty_title)
    }
}

/** [name] as one shell word: as it is when it's safe bare, else in single quotes (the web's `shellWord`). */
internal fun shellWord(name: String): String = if (SafeWord.matches(name)) name else "'" + name.replace("'", "'\\''") + "'"

private val SafeWord = Regex("""^[\w.@%+=:,/-]+$""")
