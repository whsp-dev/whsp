package dev.whsp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.text
import dev.whsp.ui.components.overlay.SCRIM
import dev.whsp.ui.components.overlay.SheetPanelContent
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_topic_name_taken
import dev.whsp.ui.resources.topic_adding
import dev.whsp.ui.resources.topic_adding_button
import dev.whsp.ui.resources.topic_new
import dev.whsp.ui.resources.topics_add
import dev.whsp.ui.topics.TopicItem
import dev.whsp.ui.topics.TopicNameForm
import dev.whsp.ui.topics.TopicsScreen
import dev.whsp.ui.topics.TopicsUiState
import org.jetbrains.compose.resources.stringResource

private const val DAY = 86_400_000L

internal val sampleTopics = listOf(
    TopicItem("t1", "backups", NOW - 2 * DAY, muted = false),
    TopicItem("t3", "ci", NOW - 8 * DAY, muted = false),
    TopicItem("t2", "nas", NOW - 24 * DAY, muted = false),
    TopicItem("t4", "weekly-digest", NOW - 35 * DAY, muted = true),
)

internal val topicsList = TopicsUiState(topics = sampleTopics)
internal val topicsEmpty = TopicsUiState()
internal val topicsNewer = TopicsUiState(topics = sampleTopics, editable = false)

@Composable
internal fun Topics(state: TopicsUiState, selected: String? = null) =
    TopicsScreen(state, remember { TextFieldState() }, onBack = {}, onOpen = {}, onAdd = {}, onSubmit = {}, onDismissAdd = {}, selected = selected)

/** [screen] dimmed, with [sheet] at the bottom edge, as a bottom sheet shows over it: a modal is a window the capture can't see. */
@Composable
internal fun OverSheet(screen: @Composable () -> Unit, label: String, sheet: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        screen()
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = SCRIM)))
        SheetPanelContent(label = label, onClose = {}, modifier = Modifier.align(Alignment.BottomCenter)) { sheet() }
    }
}

/** [screen] dimmed, with [dialog] in the middle, as a dialog shows over it. */
@Composable
internal fun OverDialog(screen: @Composable () -> Unit, dialog: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        screen()
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = SCRIM)))
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { dialog() }
    }
}

/** The Add sheet over the list: typing, saving, or the name refused. */
@Composable
internal fun AddSheet(busy: Boolean = false, error: UiMessage? = null) = OverSheet({ Topics(topicsList) }, stringResource(Res.string.topic_new)) {
    TopicNameForm(
        remember { TextFieldState("nas-backups") },
        submit = stringResource(Res.string.topics_add),
        busySubmit = stringResource(Res.string.topic_adding_button),
        busyMessage = stringResource(Res.string.topic_adding),
        icon = Lucide.Plus,
        busy = busy,
        nameError = error?.text(),
        sheetError = null,
        onSubmit = {},
    )
}

internal val nameTaken = UiMessage(Res.string.error_topic_name_taken)
