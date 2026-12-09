package dev.whsp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.whsp.data.Device
import dev.whsp.data.DeviceList
import dev.whsp.ui.components.layout.ColumnMax
import dev.whsp.ui.components.overlay.ConfirmActions
import dev.whsp.ui.components.overlay.DialogPanelContent
import dev.whsp.ui.components.overlay.SheetPanelContent
import dev.whsp.ui.devices.DevicesScreen
import dev.whsp.ui.devices.DevicesUiState
import dev.whsp.ui.devices.NoRoom
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.devices_keep
import dev.whsp.ui.resources.devices_no_room_label
import dev.whsp.ui.resources.devices_remove_confirm
import dev.whsp.ui.resources.devices_remove_text
import dev.whsp.ui.resources.devices_remove_title
import dev.whsp.ui.settings.SettingsScreen
import dev.whsp.ui.settings.SettingsUiState
import dev.whsp.ui.theme.ThemeChoice
import org.jetbrains.compose.resources.stringResource

private const val DAY = 86_400_000L
private const val SCRIM = 0.7f

// The devices of design/devices.html, as the server lists them at NOW: names as each app seals them.
private val pixel = Device("pixel", browser = false, "Pixel 8", NOW - 36 * DAY, NOW - HOUR_MS, NOW + 60 * DAY, thisDevice = true)
private val iphone = Device("iphone", browser = false, "iPhone", NOW - 24 * DAY, NOW - 3 * DAY, NOW + 57 * DAY)
private val ipad = Device("ipad", browser = false, "iPad", NOW - 49 * DAY, NOW - DAY, NOW + 59 * DAY)
private val firefox = Device("ff", browser = true, "Firefox on macOS", NOW - 4 * DAY, NOW - 2 * HOUR_MS, NOW + 60 * DAY)
private val chrome = Device("chrome", browser = true, "Chrome on Windows", NOW - 2 * DAY, NOW - HOUR_MS, NOW + 60 * DAY)
private val galaxy = Device("galaxy", browser = false, "Galaxy S21", NOW - 158 * DAY, NOW - 41 * DAY, NOW + 19 * DAY)
private val unnamed = Device("old", browser = false, null, NOW - 90 * DAY, NOW - 5 * DAY, NOW + 55 * DAY)
private const val HOUR_MS = 3_600_000L

internal val devicesRoom = DeviceList(listOf(pixel, iphone), max = 3)
internal val devicesFull = DeviceList(listOf(pixel, firefox, galaxy), max = 3)
internal val devicesWaiting = DeviceList(listOf(firefox, iphone, galaxy), max = 3)
internal val devicesNoLimit = DeviceList(listOf(pixel, firefox, iphone, ipad, chrome, unnamed), max = null)
internal val devicesLarge = DeviceList(listOf(pixel, firefox, iphone, ipad, chrome), max = 50)
internal val devicesTablet = DeviceList(listOf(ipad.copy(thisDevice = true), pixel.copy(thisDevice = false), galaxy), max = 3)

@Composable
internal fun Devices(state: DevicesUiState) = DevicesScreen(state, onBack = {}, onRemove = {}, onReplace = {}, onRetry = {})

@Composable
internal fun Devices(list: DeviceList) = Devices(DevicesUiState.Success(list, NOW))

/** Settings with the account's [list] counted, and whether there's room for this device. */
@Composable
internal fun SettingsWithDevices(list: DeviceList, noRoom: Boolean = false) = SettingsScreen(
    SettingsUiState(SAMPLE_EMAIL, "whsp.dev", ThemeChoice.System, "0.1.0", devices = list, nowMs = NOW, noRoom = noRoom),
    notificationsOn = !noRoom,
    onBack = {},
    onTheme = {},
    onNotifications = {},
    onAbout = {},
    onChanges = {},
    onLock = {},
    onSignOut = {},
    onDeleteAccount = {},
)

/** Remove asks first, over the full list. */
@Composable
internal fun RemoveConfirm(list: DeviceList = devicesFull) = Box(Modifier.fillMaxSize()) {
    Devices(list)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = SCRIM)))
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        DialogPanelContent(
            title = stringResource(Res.string.devices_remove_title, galaxy.name.orEmpty()),
            text = stringResource(Res.string.devices_remove_text),
            modifier = Modifier.padding(16.dp),
        ) {
            ConfirmActions(
                keep = stringResource(Res.string.devices_keep),
                confirm = stringResource(Res.string.devices_remove_confirm),
                icon = Lucide.X,
                busy = false,
                onConfirm = {},
                onKeep = {},
            )
        }
    }
}

/** Turning notifications on with no room: the sheet over Settings (P5, T3). */
@Composable
internal fun NoRoomOverSettings(replacing: String? = null) = Box(Modifier.fillMaxSize()) {
    SettingsWithDevices(devicesWaiting, noRoom = true)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = SCRIM)))
    SheetPanelContent(
        label = stringResource(Res.string.devices_no_room_label),
        onClose = {},
        modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = ColumnMax),
    ) { NoRoom(devicesWaiting, NOW, replacing, error = null, onReplace = {}, onDismiss = {}) }
}
