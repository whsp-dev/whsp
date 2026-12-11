package dev.whsp.ui.topics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import dev.whsp.ui.common.ListFocus
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.formatDate
import dev.whsp.ui.common.text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.feedback.EmptyState
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.components.selection.ChoiceCards
import dev.whsp.ui.components.selection.ChoiceOption
import dev.whsp.ui.components.text.Footnote
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.components.topic.TopicRow
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.topic_adding
import dev.whsp.ui.resources.topic_adding_button
import dev.whsp.ui.resources.topic_kind_fixed
import dev.whsp.ui.resources.topic_kind_label
import dev.whsp.ui.resources.topic_kind_sealed
import dev.whsp.ui.resources.topic_kind_sealed_note
import dev.whsp.ui.resources.topic_kind_webhook
import dev.whsp.ui.resources.topic_kind_webhook_note
import dev.whsp.ui.resources.topic_new
import dev.whsp.ui.resources.topic_open
import dev.whsp.ui.resources.topic_open_not_carried
import dev.whsp.ui.resources.topic_open_paused
import dev.whsp.ui.resources.topics_add
import dev.whsp.ui.resources.topics_added
import dev.whsp.ui.resources.topics_empty_body
import dev.whsp.ui.resources.topics_empty_title
import dev.whsp.ui.resources.topics_intro
import dev.whsp.ui.resources.topics_sealed
import dev.whsp.ui.resources.topics_title
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

private val Chevron = 16.dp

/**
 * Topics (docs/MOBILE.md, A5): what a topic is, **Add topic** at the top whether the list is empty or not (so nothing moves when
 * the first arrives), every topic as a [TopicRow] that opens its screen, muted ones dashed, paused ones dimmed and tagged, and what
 * the server holds of them.
 * [selected] is the topic open beside the list on a wide window,
 * which also takes the heading's cursor. A topic deleted from its screen leaves focus where it was ([focus]).
 */
@Composable
fun TopicsScreen(
    uiState: TopicsUiState,
    name: TextFieldState,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onAdd: () -> Unit,
    onSubmit: () -> Unit,
    onDismissAdd: () -> Unit,
    modifier: Modifier = Modifier,
    selected: String? = null,
    onWay: (Boolean) -> Unit = {},
    focus: ListFocus = remember { ListFocus() },
) {
    ScreenColumn(modifier) {
        BackBar(onBack)
        PageHeading(
            stringResource(Res.string.topics_title),
            focus.heading(),
            description = stringResource(Res.string.topics_intro),
            cursor = selected == null,
        )
        // Says Added for a moment once a topic was added (design/LANGUAGE.md, Done), read out as it changes.
        Button(
            stringResource(if (uiState.justAdded) Res.string.topics_added else Res.string.topics_add),
            onClick = onAdd,
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            icon = if (uiState.justAdded) Lucide.Check else Lucide.Plus,
        )
        if (uiState.topics.isEmpty()) {
            EmptyState(stringResource(Res.string.topics_empty_title), text = stringResource(Res.string.topics_empty_body))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
                uiState.topics.forEach { topic ->
                    val label = openLabel(topic)
                    TopicRow(
                        name = topic.name,
                        added = formatDate(topic.addedAtMs),
                        muted = topic.muted,
                        webhook = topic.webhook,
                        modifier = focus.row(topic.id).semantics { contentDescription = label },
                        onClick = { onOpen(topic.id) },
                        selected = topic.id == selected,
                        paused = topic.paused,
                        gone = topic.gone,
                    ) {
                        Icon(Lucide.ChevronRight, contentDescription = null, tint = WhspTheme.colors.fgMuted, modifier = Modifier.size(Chevron))
                    }
                }
            }
        }
        Footnote(stringResource(Res.string.topics_sealed), Lucide.Lock)
    }
    TopicNameSheet(
        visible = uiState.adding,
        title = stringResource(Res.string.topic_new),
        name = name,
        submit = stringResource(Res.string.topics_add),
        busySubmit = stringResource(Res.string.topic_adding_button),
        busyMessage = stringResource(Res.string.topic_adding),
        icon = Lucide.Plus,
        busy = uiState.busy,
        nameError = uiState.nameError?.text(),
        sheetError = uiState.sheetError?.text(),
        onSubmit = onSubmit,
        onDismiss = onDismissAdd,
        choice = { WayChoice(uiState.webhook, uiState.server, enabled = !uiState.busy, onWay = onWay) },
    )
}

/**
 * How the new topic receives messages (design/webhooks.md): Sealed or Webhook, two equal cards, Sealed picked as the sheet opens
 * and neither called the better one, with why it can't change later under them. [server] seals a webhook topic's messages.
 */
@Composable
internal fun WayChoice(webhook: Boolean, server: String, enabled: Boolean, onWay: (Boolean) -> Unit) {
    ChoiceCards(
        legend = stringResource(Res.string.topic_kind_label),
        options = listOf(
            ChoiceOption(false, stringResource(Res.string.topic_kind_sealed), Lucide.Lock, stringResource(Res.string.topic_kind_sealed_note)),
            ChoiceOption(true, stringResource(Res.string.topic_kind_webhook), Lucide.Webhook, stringResource(Res.string.topic_kind_webhook_note, server)),
        ),
        selected = webhook,
        onSelect = onWay,
        hint = stringResource(Res.string.topic_kind_fixed),
        enabled = enabled,
    )
}

/** What a screen reader says of [topic]'s row: that it opens, and why it takes no messages when it doesn't. */
@Composable
private fun openLabel(topic: TopicItem): String = stringResource(
    when {
        topic.gone -> Res.string.topic_open_not_carried
        topic.paused -> Res.string.topic_open_paused
        else -> Res.string.topic_open
    },
    topic.name,
)
