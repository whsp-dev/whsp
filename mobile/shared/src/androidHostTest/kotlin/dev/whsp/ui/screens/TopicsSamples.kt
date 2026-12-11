package dev.whsp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.whsp.core.WhspProtocol
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.text
import dev.whsp.ui.components.layout.ColumnMax
import dev.whsp.ui.components.overlay.ConfirmActions
import dev.whsp.ui.components.overlay.DialogPanelContent
import dev.whsp.ui.components.overlay.SCRIM
import dev.whsp.ui.components.overlay.SheetPanelContent
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_topic_disabled
import dev.whsp.ui.resources.error_topic_name_taken
import dev.whsp.ui.resources.send_title
import dev.whsp.ui.resources.topic_adding
import dev.whsp.ui.resources.topic_adding_button
import dev.whsp.ui.resources.topic_delete
import dev.whsp.ui.resources.topic_delete_keep
import dev.whsp.ui.resources.topic_delete_text
import dev.whsp.ui.resources.topic_delete_title
import dev.whsp.ui.resources.topic_example_message
import dev.whsp.ui.resources.topic_new
import dev.whsp.ui.resources.topic_not_carried
import dev.whsp.ui.resources.topic_service_sheet_title
import dev.whsp.ui.resources.topic_webhook_new_url_confirm
import dev.whsp.ui.resources.topic_webhook_new_url_keep
import dev.whsp.ui.resources.topic_webhook_new_url_text
import dev.whsp.ui.resources.topic_webhook_new_url_title
import dev.whsp.ui.resources.topics_add
import dev.whsp.ui.topic.DEFAULT_PRIORITY
import dev.whsp.ui.topic.SERVICES
import dev.whsp.ui.topic.SendActions
import dev.whsp.ui.topic.SendTestForm
import dev.whsp.ui.topic.ServiceSetup
import dev.whsp.ui.topic.TopicScreen
import dev.whsp.ui.topic.TopicUiState
import dev.whsp.ui.topic.lifetimesUpTo
import dev.whsp.ui.topics.TopicItem
import dev.whsp.ui.topics.TopicNameForm
import dev.whsp.ui.topics.TopicsScreen
import dev.whsp.ui.topics.TopicsUiState
import dev.whsp.ui.topics.WayChoice
import org.jetbrains.compose.resources.stringResource

private const val DAY = 86_400_000L

internal val sampleTopics = listOf(
    TopicItem("t1", "backups", NOW - 2 * DAY, muted = false),
    TopicItem("t3", "ci", NOW - 8 * DAY, muted = false),
    TopicItem("t5", "front-door", NOW - 6 * DAY, muted = false, webhook = true),
    TopicItem("t2", "nas", NOW - 24 * DAY, muted = false),
    TopicItem("t4", "weekly-digest", NOW - 35 * DAY, muted = true),
)

internal val topicsList = TopicsUiState(topics = sampleTopics)

/** An account past its plan's topic cap: its newest topics are paused. */
internal val topicsPaused = TopicsUiState(topics = sampleTopics.map { it.copy(paused = it.id == "t1" || it.id == "t5") })
internal val topicsEmpty = TopicsUiState()

@Composable
internal fun Topics(state: TopicsUiState, selected: String? = null) =
    TopicsScreen(state, remember { TextFieldState() }, onBack = {}, onOpen = {}, onAdd = {}, onSubmit = {}, onDismissAdd = {}, selected = selected)

/** [screen] dimmed, with [sheet] at the bottom edge, as a bottom sheet shows over it: a modal is a window the capture can't see. */
@Composable
internal fun OverSheet(screen: @Composable () -> Unit, label: String, sheet: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        screen()
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = SCRIM)))
        // As wide as BottomSheet lets it be: the app's column, on a tablet.
        SheetPanelContent(label = label, onClose = {}, modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = ColumnMax)) { sheet() }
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

/**
 * The Add sheet over the list: typing, saving, or the name refused, with how the topic receives messages, [webhook] picked or
 * Sealed.
 */
@Composable
internal fun AddSheet(busy: Boolean = false, error: UiMessage? = null, webhook: Boolean = false) =
    OverSheet({ Topics(topicsList) }, stringResource(Res.string.topic_new)) {
        TopicNameForm(
            remember { TextFieldState(if (webhook) "front-door" else "nas-backups") },
            submit = stringResource(Res.string.topics_add),
            busySubmit = stringResource(Res.string.topic_adding_button),
            busyMessage = stringResource(Res.string.topic_adding),
            icon = Lucide.Plus,
            busy = busy,
            nameError = error?.text(),
            sheetError = null,
            onSubmit = {},
            choice = { WayChoice(webhook, "whsp.dev", enabled = !busy, onWay = {}) },
        )
    }

internal val nameTaken = UiMessage(Res.string.error_topic_name_taken)

private const val SAMPLE_PUBLISH_KEY = "BMkRm-ZG9bz-JzCfk-R1W21Ir4GQuXUkYGa7vlk8fyNZR2aL2Ca8RNYzpoxcaVRPaSoL0VmsT1iTgYVABmAerIM"

internal val topicOpen = TopicUiState("backups", NOW - 2 * DAY, SAMPLE_PUBLISH_KEY)
internal val topicMuted = topicOpen.copy(name = "weekly-digest", addedAtMs = NOW - 35 * DAY, muted = true)
internal val topicGone = TopicUiState(gone = true)
internal val topicPaused = topicOpen.copy(paused = UiMessage(Res.string.error_topic_disabled, listOf("5")))
internal val topicNotCarried = topicOpen.copy(paused = UiMessage(Res.string.topic_not_carried), notCarried = true)
internal val topicsNotCarried = TopicsUiState(topics = sampleTopics.map { it.copy(paused = it.id == "t5", gone = it.id == "t1") })

private const val SAMPLE_HOOK_URL = "https://whsp.dev/v1/hook/whsp_hook_q3Lx8VnR0cTb2WkYp5dHsAq3Lx8VnR0cTb2WkYp5d"

internal val topicWebhook = TopicUiState(
    "front-door",
    NOW - 6 * DAY,
    SAMPLE_PUBLISH_KEY,
    webhook = true,
    webhookUrl = SAMPLE_HOOK_URL,
    webhookUrlShown = SAMPLE_HOOK_URL.indexOf("whsp_hook_") + "whsp_hook_".length,
)
internal val topicWebhookRenewed = topicWebhook.copy(newUrl = true)
internal val topicWebhookNoUrl = topicWebhook.copy(webhookUrl = null)

@Composable
internal fun Topic(state: TopicUiState, besideList: Boolean = false) = TopicScreen(
    state,
    remember { TextFieldState() },
    onBack = {},
    onMute = {},
    onRename = {},
    onSubmitRename = {},
    onDismissRename = {},
    onDelete = {},
    onConfirmDelete = {},
    onKeep = {},
    send = sampleSend(),
    besideList = besideList,
)

@Composable
private fun sampleSend(body: String = "") = SendActions(
    title = remember { TextFieldState() },
    body = remember { TextFieldState(body) },
    onOpen = {},
    onPriority = {},
    onTtl = {},
    onSubmit = {},
    onDismiss = {},
)

/** Send a test over the topic: filled in, going, or gone with its button saying so and its fields cleared; to a [webhook] topic, posted. */
@Composable
internal fun SendSheet(busy: Boolean = false, sent: Boolean = false, webhook: Boolean = false) {
    val topic = if (webhook) topicWebhook else topicOpen
    OverSheet({ Topic(topic) }, stringResource(Res.string.send_title, topic.name)) {
        val send = sampleSend(if (sent) "" else stringResource(Res.string.topic_example_message, topic.name))
        SendTestForm(
            send.title,
            send.body,
            DEFAULT_PRIORITY,
            lifetimes = lifetimesUpTo(WhspProtocol.MAX_TTL_SECONDS),
            ttl = WhspProtocol.DEFAULT_TTL_SECONDS,
            busy = busy,
            sent = sent,
            justSent = sent,
            error = null,
            onPriority = {},
            onTtl = {},
            onSubmit = {},
            webhook = webhook,
        )
    }
}

/** A service's sheet over the webhook topic: GitHub's URL, then where to paste it. */
@Composable
internal fun ServiceSheet() {
    val service = SERVICES.first()
    OverSheet({ Topic(topicWebhook) }, stringResource(Res.string.topic_service_sheet_title, service.name, topicWebhook.name)) {
        ServiceSetup(service, topicWebhook.name, SAMPLE_HOOK_URL, topicWebhook.webhookUrlShown)
    }
}

/** Delete asks first, over the topic. */
@Composable
internal fun DeleteConfirm(busy: Boolean = false, error: UiMessage? = null) = OverDialog({ Topic(topicOpen) }) {
    DialogPanelContent(
        title = stringResource(Res.string.topic_delete_title, topicOpen.name),
        text = stringResource(Res.string.topic_delete_text),
        modifier = Modifier.padding(16.dp),
        error = error?.text(),
    ) {
        ConfirmActions(
            keep = stringResource(Res.string.topic_delete_keep),
            confirm = stringResource(Res.string.topic_delete),
            icon = Lucide.Trash2,
            busy = busy,
            onConfirm = {},
            onKeep = {},
        )
    }
}

/** New URL asks first, over the webhook topic: the old URL stops at once. */
@Composable
internal fun NewUrlConfirm(busy: Boolean = false) = OverDialog({ Topic(topicWebhook) }) {
    DialogPanelContent(
        title = stringResource(Res.string.topic_webhook_new_url_title, topicWebhook.name),
        text = stringResource(Res.string.topic_webhook_new_url_text),
        modifier = Modifier.padding(16.dp),
    ) {
        ConfirmActions(
            keep = stringResource(Res.string.topic_webhook_new_url_keep),
            confirm = stringResource(Res.string.topic_webhook_new_url_confirm),
            icon = Lucide.RotateCcw,
            busy = busy,
            onConfirm = {},
            onKeep = {},
            destructive = false,
        )
    }
}
