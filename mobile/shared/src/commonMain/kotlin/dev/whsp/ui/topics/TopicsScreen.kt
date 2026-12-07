package dev.whsp.ui.topics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.formatDate
import dev.whsp.ui.common.text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.feedback.AlertTone
import dev.whsp.ui.components.feedback.EmptyState
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.components.text.Footnote
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.components.topic.TopicRow
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.topic_adding
import dev.whsp.ui.resources.topic_adding_button
import dev.whsp.ui.resources.topic_new
import dev.whsp.ui.resources.topic_open
import dev.whsp.ui.resources.topics_add
import dev.whsp.ui.resources.topics_empty_body
import dev.whsp.ui.resources.topics_empty_title
import dev.whsp.ui.resources.topics_intro
import dev.whsp.ui.resources.topics_read_only
import dev.whsp.ui.resources.topics_sealed
import dev.whsp.ui.resources.topics_title
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

private val Chevron = 16.dp

/**
 * Topics (docs/MOBILE.md, A5): what a topic is, **Add topic** at the top whether the list is empty or not (so nothing moves when
 * the first arrives), every topic as a [TopicRow] that opens its screen, muted ones dashed, and what the server holds of them. A
 * vault a newer whsp saved is listed but can't be changed here. [selected] is the topic open beside the list on a wide window,
 * which also takes the heading's cursor.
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
) {
    ScreenColumn(modifier) {
        BackBar(onBack)
        PageHeading(stringResource(Res.string.topics_title), description = stringResource(Res.string.topics_intro), cursor = selected == null)
        if (uiState.editable) {
            Button(stringResource(Res.string.topics_add), onClick = onAdd, modifier = Modifier.fillMaxWidth(), icon = Lucide.Plus)
        } else {
            FormAlert(stringResource(Res.string.topics_read_only), tone = AlertTone.Warning, icon = Lucide.Info)
        }
        if (uiState.topics.isEmpty()) {
            EmptyState(stringResource(Res.string.topics_empty_title), text = stringResource(Res.string.topics_empty_body))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
                uiState.topics.forEach { topic ->
                    val label = stringResource(Res.string.topic_open, topic.name)
                    TopicRow(
                        name = topic.name,
                        added = formatDate(topic.addedAtMs),
                        muted = topic.muted,
                        modifier = Modifier.semantics { contentDescription = label },
                        onClick = { onOpen(topic.id) },
                        selected = topic.id == selected,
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
    )
}
