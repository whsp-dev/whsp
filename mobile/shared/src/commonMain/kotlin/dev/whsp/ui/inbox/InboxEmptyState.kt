package dev.whsp.ui.inbox

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonSize
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.code.CodeBlock
import dev.whsp.ui.components.feedback.EmptyState
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.inbox_all_muted_body
import dev.whsp.ui.resources.inbox_all_muted_title
import dev.whsp.ui.resources.inbox_empty_body
import dev.whsp.ui.resources.inbox_empty_command
import dev.whsp.ui.resources.inbox_empty_command_label
import dev.whsp.ui.resources.inbox_empty_title
import dev.whsp.ui.resources.inbox_empty_title_priority
import dev.whsp.ui.resources.inbox_empty_title_topic
import dev.whsp.ui.resources.inbox_empty_title_topic_priority
import dev.whsp.ui.resources.inbox_example_topic
import dev.whsp.ui.resources.inbox_no_topics_body
import dev.whsp.ui.resources.inbox_no_topics_title
import dev.whsp.ui.resources.inbox_nothing_unread_body
import dev.whsp.ui.resources.inbox_nothing_unread_title
import dev.whsp.ui.resources.inbox_open_topics
import dev.whsp.ui.resources.inbox_search_empty_done
import dev.whsp.ui.resources.inbox_search_empty_partial
import dev.whsp.ui.resources.inbox_search_empty_title
import dev.whsp.ui.resources.priority_high
import org.jetbrains.compose.resources.stringResource

/**
 * What the inbox says with nothing to show (docs/MOBILE.md: empty states teach): where messages come from. Topics are made in the
 * web app for now, so the way there opens it; an empty list gives the `whsp pub` line that would fill it.
 */
@Composable
internal fun InboxEmptyState(uiState: InboxUiState, onOpenTopics: () -> Unit, modifier: Modifier = Modifier) {
    when (uiState.empty) {
        InboxEmpty.NoTopics ->
            EmptyState(stringResource(Res.string.inbox_no_topics_title), modifier, stringResource(Res.string.inbox_no_topics_body)) {
                OpenTopics(onOpenTopics)
            }
        InboxEmpty.AllMuted ->
            EmptyState(stringResource(Res.string.inbox_all_muted_title), modifier, stringResource(Res.string.inbox_all_muted_body)) {
                OpenTopics(onOpenTopics)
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
        InboxEmpty.NoMessages -> {
            val topic = uiState.exampleTopic ?: stringResource(Res.string.inbox_example_topic)
            EmptyState(emptyTitle(uiState), modifier, stringResource(Res.string.inbox_empty_body)) {
                CodeBlock(stringResource(Res.string.inbox_empty_command, shellWord(topic)), label = stringResource(Res.string.inbox_empty_command_label))
            }
        }
        null -> Unit
    }
}

@Composable
private fun OpenTopics(onOpenTopics: () -> Unit) {
    Button(
        stringResource(Res.string.inbox_open_topics),
        onClick = onOpenTopics,
        variant = ButtonVariant.Secondary,
        size = ButtonSize.Sm,
        icon = Lucide.ExternalLink,
    )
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
