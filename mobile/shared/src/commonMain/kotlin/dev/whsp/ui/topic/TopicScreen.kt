package dev.whsp.ui.topic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.formatDate
import dev.whsp.ui.common.text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.code.CodeBlock
import dev.whsp.ui.components.code.KeyField
import dev.whsp.ui.components.feedback.AlertTone
import dev.whsp.ui.components.feedback.EmptyState
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.field.FieldHint
import dev.whsp.ui.components.layout.ButtonPair
import dev.whsp.ui.components.layout.ColumnMax
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.components.navigation.SettingRow
import dev.whsp.ui.components.overlay.Dialog
import dev.whsp.ui.components.selection.Toggle
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.components.text.OrDivider
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.inbox.shellWord
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.back
import dev.whsp.ui.resources.topic_actions_label
import dev.whsp.ui.resources.topic_added_sealed
import dev.whsp.ui.resources.topic_added_sealed_muted
import dev.whsp.ui.resources.topic_added_webhook
import dev.whsp.ui.resources.topic_added_webhook_muted
import dev.whsp.ui.resources.topic_delete
import dev.whsp.ui.resources.topic_delete_keep
import dev.whsp.ui.resources.topic_delete_text
import dev.whsp.ui.resources.topic_delete_title
import dev.whsp.ui.resources.topic_example_message
import dev.whsp.ui.resources.topic_gone
import dev.whsp.ui.resources.topic_mute
import dev.whsp.ui.resources.topic_mute_help
import dev.whsp.ui.resources.topic_publish_key_label
import dev.whsp.ui.resources.topic_publish_key_note
import dev.whsp.ui.resources.topic_publish_key_share
import dev.whsp.ui.resources.topic_rename
import dev.whsp.ui.resources.topic_rename_save
import dev.whsp.ui.resources.topic_rename_title
import dev.whsp.ui.resources.topic_saving
import dev.whsp.ui.resources.topic_send_command
import dev.whsp.ui.resources.topic_send_label
import dev.whsp.ui.resources.topic_send_note
import dev.whsp.ui.resources.topic_send_share
import dev.whsp.ui.resources.topic_send_test
import dev.whsp.ui.resources.topic_webhook_new_url
import dev.whsp.ui.resources.topic_webhook_new_url_confirm
import dev.whsp.ui.resources.topic_webhook_new_url_done
import dev.whsp.ui.resources.topic_webhook_new_url_keep
import dev.whsp.ui.resources.topic_webhook_new_url_text
import dev.whsp.ui.resources.topic_webhook_new_url_title
import dev.whsp.ui.resources.topic_webhook_url_copy
import dev.whsp.ui.resources.topic_webhook_url_help
import dev.whsp.ui.resources.topic_webhook_url_hidden
import dev.whsp.ui.resources.topic_webhook_url_hide
import dev.whsp.ui.resources.topic_webhook_url_label
import dev.whsp.ui.resources.topic_webhook_url_missing
import dev.whsp.ui.resources.topic_webhook_url_missing_read_only
import dev.whsp.ui.resources.topic_webhook_url_reveal
import dev.whsp.ui.resources.topics_read_only
import dev.whsp.ui.theme.WhspTheme
import dev.whsp.ui.topics.TopicNameSheet
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * One topic (docs/MOBILE.md, A5): its publish key and the ready `whsp pub` line, each to copy or share (they work offline), or for a
 * webhook topic its URL, concealed until revealed, to copy, with Send a test and New URL, which asks first ([WebhookCard]); then
 * Mute as a switch with its result, Rename and Delete as rows, which a vault a newer whsp saved leaves out. Delete asks first.
 * A topic deleted on another device says so. [besideList], it fills its pane beside Topics, with no back arrow.
 */
@Composable
fun TopicScreen(
    uiState: TopicUiState,
    name: TextFieldState,
    onBack: () -> Unit,
    onMute: (Boolean) -> Unit,
    onRename: () -> Unit,
    onSubmitRename: () -> Unit,
    onDismissRename: () -> Unit,
    onDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onKeep: () -> Unit,
    send: SendActions,
    modifier: Modifier = Modifier,
    besideList: Boolean = false,
    newUrl: NewUrlActions = NewUrlActions(),
) {
    ScreenColumn(modifier, maxWidth = if (besideList) Dp.Unspecified else ColumnMax) {
        BackBar(onBack = onBack.takeUnless { besideList })
        if (uiState.gone) {
            EmptyState(stringResource(Res.string.topic_gone)) {
                if (!besideList) Button(stringResource(Res.string.back), onClick = onBack, variant = ButtonVariant.Secondary)
            }
            return@ScreenColumn
        }
        val added = formatDate(uiState.addedAtMs)
        PageHeading(uiState.name, meta = stringResource(addedLine(uiState.webhook, uiState.muted), added))
        FormAlert(uiState.error?.text())
        if (!uiState.editable) FormAlert(stringResource(Res.string.topics_read_only), tone = AlertTone.Warning, icon = Lucide.Info)
        if (uiState.webhook) {
            WebhookCard(uiState, onSend = send.onOpen, onNewUrl = newUrl.onOpen)
        } else {
            SealedCards(uiState, onSend = send.onOpen)
        }
        if (uiState.editable) {
            ManageCard(uiState, onMute, onRename, onDelete)
        }
    }
    RenameSheet(uiState, name, onSubmitRename, onDismissRename)
    DeleteConfirm(uiState, onConfirmDelete, onKeep)
    NewUrlConfirm(uiState, newUrl)
    SendSheet(uiState, send)
}

/** A sealed topic's publish key, then the `whsp pub` line that sends to it, or Send a test from here. */
// Two cards in the screen's column, which spaces them as it spaces the rest; a wrapper here would change that spacing.
@Suppress("MultipleEmitters")
@Composable
private fun SealedCards(uiState: TopicUiState, onSend: () -> Unit) {
    Card(stringResource(Res.string.topic_publish_key_label), meta = stringResource(Res.string.topic_publish_key_note)) {
        KeyField(
            uiState.publicKey,
            label = stringResource(Res.string.topic_publish_key_share, uiState.name),
            share = true,
        )
    }
    Card(stringResource(Res.string.topic_send_label), meta = stringResource(Res.string.topic_send_note)) {
        CodeBlock(
            pubLine(uiState.publicKey, stringResource(Res.string.topic_example_message, uiState.name)),
            label = stringResource(Res.string.topic_send_share, uiState.name),
            share = true,
        )
        OrDivider(Modifier.padding(vertical = WhspTheme.spacing.four))
        Button(stringResource(Res.string.topic_send_test), onClick = onSend, modifier = Modifier.fillMaxWidth(), icon = Lucide.Send)
    }
}

/**
 * A webhook topic's URL (design/webhooks.md), concealed after the token's start until the eye shows it, to copy, and where it
 * goes; then Send a test, which posts to it as any app would, and New URL, which makes another (the old one stops at once). A
 * vault with no token for it says so, and New URL makes one; a vault a newer whsp saved has no New URL, and says to update.
 */
@Composable
private fun WebhookCard(uiState: TopicUiState, onSend: () -> Unit, onNewUrl: () -> Unit) {
    val url = uiState.webhookUrl
    // Shown whole only while asked, and hidden again when the URL is replaced; on this screen alone, as a password field's eye.
    var revealed by rememberSaveable(url) { mutableStateOf(false) }
    Card(stringResource(Res.string.topic_webhook_url_label)) {
        Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
            if (url != null) {
                Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.oneHalf)) {
                    KeyField(
                        url,
                        label = stringResource(Res.string.topic_webhook_url_copy, uiState.name),
                        concealFrom = uiState.webhookUrlShown,
                        revealed = revealed,
                        revealLabel = stringResource(
                            if (revealed) Res.string.topic_webhook_url_hide else Res.string.topic_webhook_url_reveal,
                            uiState.name,
                        ),
                        onReveal = { revealed = !revealed },
                        concealedLabel = stringResource(Res.string.topic_webhook_url_hidden),
                    )
                    FieldHint(stringResource(Res.string.topic_webhook_url_help))
                }
            } else {
                // A vault a newer whsp saved is only read here, so New URL isn't offered: the hint says how to get one.
                FieldHint(
                    stringResource(
                        if (uiState.editable) Res.string.topic_webhook_url_missing else Res.string.topic_webhook_url_missing_read_only,
                    ),
                )
            }
            // Side by side, each half the card, as the mock has them, unless a language's words don't fit.
            if (url != null || uiState.editable) {
                ButtonPair {
                    if (url != null) {
                        Button(
                            stringResource(Res.string.topic_send_test),
                            onClick = onSend,
                            icon = Lucide.Send,
                            enabled = uiState.working == null || uiState.working == TopicWork.Send,
                        )
                    }
                    if (uiState.editable) {
                        Button(
                            stringResource(Res.string.topic_webhook_new_url),
                            onClick = onNewUrl,
                            variant = ButtonVariant.Secondary,
                            icon = Lucide.RotateCcw,
                            busy = uiState.working == TopicWork.NewUrl,
                            enabled = uiState.working == null || uiState.working == TopicWork.NewUrl,
                        )
                    }
                }
            }
            if (uiState.newUrl) FieldHint(stringResource(Res.string.topic_webhook_new_url_done), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

/** The line under the topic's name: when it was added, how it receives messages, and whether it's muted. */
private fun addedLine(webhook: Boolean, muted: Boolean): StringResource = when {
    webhook && muted -> Res.string.topic_added_webhook_muted
    webhook -> Res.string.topic_added_webhook
    muted -> Res.string.topic_added_sealed_muted
    else -> Res.string.topic_added_sealed
}

/** The Send a test sheet's text, and what its controls do: opened from the topic, a priority picked, sent, or closed. */
class SendActions(
    val title: TextFieldState,
    val body: TextFieldState,
    val onOpen: () -> Unit,
    val onPriority: (Int) -> Unit,
    val onSubmit: () -> Unit,
    val onDismiss: () -> Unit,
)

/** New URL pressed, then made or kept in its confirm. */
class NewUrlActions(val onOpen: () -> Unit = {}, val onConfirm: () -> Unit = {}, val onKeep: () -> Unit = {})

/** Mute, Rename and Delete, with what muting does just under them, as a field's hint sits under its field. */
@Composable
private fun ManageCard(uiState: TopicUiState, onMute: (Boolean) -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.oneHalf)) {
        Card(stringResource(Res.string.topic_actions_label), padded = false, active = false) {
            // The switch is a row of its own (the whole row toggles, at least a touch target tall), set in as a setting row is.
            Toggle(
                uiState.muted,
                onCheckedChange = onMute,
                label = stringResource(Res.string.topic_mute),
                modifier = Modifier.padding(horizontal = WhspTheme.spacing.four),
            )
            SettingRow(stringResource(Res.string.topic_rename), divider = true, onClick = onRename.takeIf { uiState.working == null })
            SettingRow(stringResource(Res.string.topic_delete), danger = true, divider = true, onClick = onDelete.takeIf { uiState.working == null })
        }
        FieldHint(stringResource(Res.string.topic_mute_help))
    }
}

/** The Add sheet, filled in with the topic's name, saving with Save. */
@Composable
private fun RenameSheet(uiState: TopicUiState, name: TextFieldState, onSubmitRename: () -> Unit, onDismissRename: () -> Unit) {
    TopicNameSheet(
        visible = uiState.renaming,
        title = stringResource(Res.string.topic_rename_title, uiState.name),
        name = name,
        submit = stringResource(Res.string.topic_rename_save),
        busySubmit = stringResource(Res.string.topic_rename_save),
        busyMessage = stringResource(Res.string.topic_saving),
        icon = null,
        busy = uiState.working == TopicWork.Rename,
        nameError = uiState.nameError?.text(),
        sheetError = uiState.sheetError?.text(),
        onSubmit = onSubmitRename,
        onDismiss = onDismissRename,
    )
}

/** Send a test, as [send] fills and handles it, with how it's going from [uiState]. */
@Composable
private fun SendSheet(uiState: TopicUiState, send: SendActions) {
    SendTestSheet(
        visible = uiState.sending,
        name = uiState.name,
        title = send.title,
        body = send.body,
        priority = uiState.priority,
        busy = uiState.working == TopicWork.Send,
        webhook = uiState.webhook,
        sent = uiState.sent,
        justSent = uiState.justSent,
        error = uiState.sendError?.text(),
        onPriority = send.onPriority,
        onSubmit = send.onSubmit,
        onDismiss = send.onDismiss,
    )
}

/** Delete asks first, with the web's words: what goes, and that it can't come back. */
@Composable
private fun DeleteConfirm(uiState: TopicUiState, onConfirmDelete: () -> Unit, onKeep: () -> Unit) {
    Dialog(
        visible = uiState.confirmingDelete,
        onDismiss = onKeep,
        title = stringResource(Res.string.topic_delete_title, uiState.name),
        text = stringResource(Res.string.topic_delete_text),
    ) { DeleteActions(uiState.working == TopicWork.Delete, onConfirmDelete, onKeep) }
}

/** New URL asks first while there's a URL to lose: it stops working at once, and whatever posts to it needs the new one. */
@Composable
private fun NewUrlConfirm(uiState: TopicUiState, actions: NewUrlActions) {
    val busy = uiState.working == TopicWork.NewUrl
    Dialog(
        visible = uiState.confirmingNewUrl,
        onDismiss = actions.onKeep,
        title = stringResource(Res.string.topic_webhook_new_url_title, uiState.name),
        text = stringResource(Res.string.topic_webhook_new_url_text),
    ) { NewUrlButtons(busy, actions) }
}

/** Keep this URL, and Make new URL, which spins while the server makes it. */
// Both go into the dialog's row of actions, which lays them out; a wrapper here would break that row.
@Suppress("MultipleEmitters")
@Composable
internal fun NewUrlButtons(busy: Boolean, actions: NewUrlActions) {
    Button(stringResource(Res.string.topic_webhook_new_url_keep), onClick = actions.onKeep, variant = ButtonVariant.Secondary, enabled = !busy)
    Button(stringResource(Res.string.topic_webhook_new_url_confirm), onClick = actions.onConfirm, busy = busy)
}

/** Keep it, and the red Delete topic, which spins while the topic goes. */
// Both go into the dialog's row of actions, which lays them out; a wrapper here would break that row.
@Suppress("MultipleEmitters")
@Composable
internal fun DeleteActions(busy: Boolean, onConfirmDelete: () -> Unit, onKeep: () -> Unit) {
    Button(stringResource(Res.string.topic_delete_keep), onClick = onKeep, variant = ButtonVariant.Secondary, enabled = !busy)
    Button(stringResource(Res.string.topic_delete), onClick = onConfirmDelete, variant = ButtonVariant.Destructive, busy = busy)
}

/**
 * The line that sends [message] to the topic of [publicKey] from any machine with whsp: no sign-in, as the web gives it. The
 * message in double quotes, as there, unless it holds what a shell reads inside them; then in single quotes.
 */
@Composable
internal fun pubLine(publicKey: String, message: String): String {
    val quoted = if (message.none { it in DOUBLE_QUOTED_SPECIALS }) "\"$message\"" else shellWord(message)
    return stringResource(Res.string.topic_send_command, publicKey, quoted)
}

private const val DOUBLE_QUOTED_SPECIALS = "\"$`\\!"
