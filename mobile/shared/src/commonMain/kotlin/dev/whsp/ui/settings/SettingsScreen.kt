package dev.whsp.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.composeunstyled.Text
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.formatDate
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.device.DevicePips
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.components.navigation.SettingRow
import dev.whsp.ui.components.overlay.BottomSheet
import dev.whsp.ui.components.selection.ThemeToggle
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.devices.NoRoomSheet
import dev.whsp.ui.devices.placesTaken
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.changes_unseen
import dev.whsp.ui.resources.close
import dev.whsp.ui.resources.settings_about
import dev.whsp.ui.resources.settings_about_group
import dev.whsp.ui.resources.settings_account_group
import dev.whsp.ui.resources.settings_changes
import dev.whsp.ui.resources.settings_delete_account
import dev.whsp.ui.resources.settings_device_group
import dev.whsp.ui.resources.settings_devices
import dev.whsp.ui.resources.settings_lock
import dev.whsp.ui.resources.settings_notifications
import dev.whsp.ui.resources.settings_notifications_off
import dev.whsp.ui.resources.settings_notifications_on
import dev.whsp.ui.resources.settings_plan
import dev.whsp.ui.resources.settings_plan_ends
import dev.whsp.ui.resources.settings_plan_free
import dev.whsp.ui.resources.settings_plan_granted
import dev.whsp.ui.resources.settings_plan_group
import dev.whsp.ui.resources.settings_plan_messages
import dev.whsp.ui.resources.settings_plan_pro
import dev.whsp.ui.resources.settings_plan_renews
import dev.whsp.ui.resources.settings_plan_topics
import dev.whsp.ui.resources.settings_server
import dev.whsp.ui.resources.settings_server_sheet
import dev.whsp.ui.resources.settings_server_soon
import dev.whsp.ui.resources.settings_sign_out
import dev.whsp.ui.resources.settings_title
import dev.whsp.ui.resources.theme
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * Settings (docs/MOBILE.md, A7) as ordinary rows: this phone's (the server, notifications, the theme), the account's (Lock, Sign
 * out, Delete account), the account's plan and its limits once read, What's new and About. The account's card opens with its
 * devices, counted against the server's limit.
 * The Server row looks like the rest; opening it says choosing a server is coming soon.
 */
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    notificationsOn: Boolean?,
    onBack: () -> Unit,
    onTheme: (ThemeChoice) -> Unit,
    onNotifications: () -> Unit,
    onAbout: () -> Unit,
    onChanges: () -> Unit,
    onLock: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    modifier: Modifier = Modifier,
    onDevices: () -> Unit = {},
    onReplace: (String) -> Unit = {},
) {
    var serverSheet by rememberSaveable { mutableStateOf(false) }
    var noRoomSheet by rememberSaveable { mutableStateOf(false) }
    ScreenColumn(modifier) {
        BackBar(onBack)
        PageHeading(stringResource(Res.string.settings_title))
        Card(label = stringResource(Res.string.settings_device_group), padded = false) {
            SettingRow(stringResource(Res.string.settings_server), value = uiState.server, onClick = { serverSheet = true })
            SettingRow(
                stringResource(Res.string.settings_notifications),
                value = when (notificationsOn) {
                    true -> stringResource(Res.string.settings_notifications_on)
                    false -> stringResource(Res.string.settings_notifications_off)
                    null -> null
                },
                divider = true,
                // No room for this device: turning notifications on here means replacing one first (design/devices.html, P5).
                onClick = { if (uiState.noRoom) noRoomSheet = true else onNotifications() },
            )
            SettingRow(stringResource(Res.string.theme), divider = true, trailing = { ThemeToggle(uiState.theme, onTheme) })
        }
        Card(label = stringResource(Res.string.settings_account_group), meta = uiState.email, padded = false) {
            val list = uiState.devices
            SettingRow(
                stringResource(Res.string.settings_devices),
                value = list?.let { placesTaken(it.devices.size, it.max) },
                valueLead = list?.max?.let { max -> { DevicePips(list.devices.size, max) } },
                onClick = onDevices,
            )
            SettingRow(stringResource(Res.string.settings_lock), divider = true, chevron = false, onClick = onLock.takeUnless { uiState.busy })
            SettingRow(stringResource(Res.string.settings_sign_out), divider = true, chevron = false, onClick = onSignOut.takeUnless { uiState.busy })
            SettingRow(stringResource(Res.string.settings_delete_account), danger = true, divider = true, onClick = onDeleteAccount)
        }
        uiState.plan?.let { PlanCard(it) }
        Card(label = stringResource(Res.string.settings_about_group), padded = false) {
            SettingRow(
                stringResource(Res.string.settings_changes),
                value = uiState.version,
                unread = stringResource(Res.string.changes_unseen).takeIf { uiState.changesUnseen },
                onClick = onChanges,
            )
            SettingRow(stringResource(Res.string.settings_about), divider = true, onClick = onAbout)
        }
    }
    BottomSheet(visible = serverSheet, onDismiss = { serverSheet = false }, label = stringResource(Res.string.settings_server_sheet)) {
        Text(stringResource(Res.string.settings_server_soon), style = WhspTheme.type.prose, color = WhspTheme.colors.fgMuted)
        Button(stringResource(Res.string.close), onClick = { serverSheet = false }, variant = ButtonVariant.Secondary)
    }
    NoRoomSheet(
        visible = noRoomSheet && uiState.noRoom,
        list = uiState.devices,
        nowMs = uiState.nowMs,
        onReplace = onReplace,
        onDismiss = { noRoomSheet = false },
        replacing = uiState.replacing,
        error = uiState.replaceError,
    )
}

/**
 * The account's plan, Free or Pro, with when a Pro period renews or ends (or that the server gives it), and what it uses of its caps: facts only, never a price
 * or a way to buy (the stores' rules).
 */
@Composable
private fun PlanCard(plan: PlanItem) {
    Card(label = stringResource(Res.string.settings_plan_group), padded = false) {
        SettingRow(
            stringResource(Res.string.settings_plan),
            value = stringResource(if (plan.pro) Res.string.settings_plan_pro else Res.string.settings_plan_free),
            detail = if (plan.granted) {
                stringResource(Res.string.settings_plan_granted)
            } else {
                plan.endsAtMs?.let { stringResource(if (plan.renews) Res.string.settings_plan_renews else Res.string.settings_plan_ends, formatDate(it)) }
            },
        )
        SettingRow(stringResource(Res.string.settings_plan_topics), value = placesTaken(plan.topicCount, plan.maxTopicCount), divider = true)
        plan.maxDailyMessageCount?.let { max ->
            SettingRow(stringResource(Res.string.settings_plan_messages), value = placesTaken(plan.todayMessageCount, max), divider = true)
        }
    }
}
