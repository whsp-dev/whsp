package dev.whsp.ui.screens

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.whsp.ui.app.ListDetail
import dev.whsp.ui.app.Panes
import dev.whsp.ui.message.NoMessageOpen
import dev.whsp.ui.settings.SettingsScreen
import dev.whsp.ui.settings.SettingsUiState
import dev.whsp.ui.signin.SignInScreen
import dev.whsp.ui.signin.SignInUiState
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import dev.whsp.ui.topic.NoTopicOpen
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.TimeZone

// A landscape tablet's split (ListDetail's rule for 1280 dp).
private val tabletPanes = Panes(400.dp, 1.dp)

/** The screens a tablet lays out its own way, by name: what [TabletScreenshotTest] pins. */
private val screens: Map<String, @Composable () -> Unit> = mapOf(
    "two-pane" to {
        ListDetail(
            tabletPanes,
            list = { Inbox(inboxList, selected = messageOpen.message?.id) },
            detail = { Message(messageOpen, besideList = true) },
            empty = {},
        )
    },
    "two-pane-nothing-open" to { ListDetail(tabletPanes, list = { Inbox(inboxList) }, detail = null, empty = { NoMessageOpen() }) },
    "topics-two-pane" to {
        ListDetail(
            tabletPanes,
            list = { Topics(topicsList, selected = "t1") },
            detail = { Topic(topicOpen, besideList = true) },
            empty = {},
        )
    },
    "topics-add-sheet-ways" to { AddSheet(ways = true) },
    "topics-nothing-open" to { ListDetail(tabletPanes, list = { Topics(topicsList) }, detail = null, empty = { NoTopicOpen() }) },
    "inbox-alone" to { Inbox(inboxList) },
    "sign-in" to {
        SignInScreen(SignInUiState(), onSubmit = { _, _ -> }, onCreateAccount = {}, onSwitchAccount = {}, onForgotPassword = {})
    },
    "devices" to { Devices(devicesTablet) },
    "devices-no-room-sheet" to { NoRoomOverSettings() },
    "settings" to {
        SettingsScreen(
            SettingsUiState("alice@example.com", "whsp.dev", ThemeChoice.System, "0.1.0"),
            notificationsOn = true,
            onBack = {},
            onTheme = {},
            onNotifications = {},
            onAbout = {},
            onChanges = {},
            onLock = {},
            onSignOut = {},
            onDeleteAccount = {},
        )
    },
)

/**
 * Pins how a landscape tablet (1280 x 800 dp) lays the app out, in both themes, against src/androidHostTest/screenshots/tablet:
 * the inbox and a message side by side, and a screen in one column held to the app's column, centred. "inbox-alone" is the inbox
 * on a window too narrow to split, drawn this wide to show the column it keeps to.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w1280dp-h800dp-mdpi")
class TabletScreenshotTest(private val screen: String, private val theme: ThemeChoice) {
    @Before
    fun removeAnimations() {
        Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @Test
    fun `each tablet layout looks as pinned`() {
        captureRoboImage("src/androidHostTest/screenshots/tablet/$screen-${theme.name.lowercase()}.png") {
            WhspTheme(theme) {
                Box(Modifier.fillMaxSize().background(WhspTheme.colors.bgCanvas)) { screens.getValue(screen)() }
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun parameters(): List<Array<Any>> = screens.keys.flatMap { screen -> listOf(ThemeChoice.Light, ThemeChoice.Dark).map { arrayOf(screen, it) } }
    }
}
