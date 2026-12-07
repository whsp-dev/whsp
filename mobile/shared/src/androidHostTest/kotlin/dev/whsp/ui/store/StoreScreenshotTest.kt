package dev.whsp.ui.store

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import dev.whsp.data.SignInStep
import dev.whsp.ui.app.ListDetail
import dev.whsp.ui.app.panes
import dev.whsp.ui.inbox.InboxUiState
import dev.whsp.ui.message.MessageUiState
import dev.whsp.ui.screens.Inbox
import dev.whsp.ui.screens.Message
import dev.whsp.ui.signin.SignInScreen
import dev.whsp.ui.signin.SignInUiState
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.TimeZone

/** One screenshot for the store listing: its file [name] (its place in the order first), the [theme] and how to show it. */
class Shot internal constructor(
    val name: String,
    internal val theme: ThemeChoice,
    internal val show: (ComposeContentTestRule, @Composable (@Composable () -> Unit) -> Unit) -> Unit,
) {
    override fun toString() = name
}

private fun screen(name: String, theme: ThemeChoice, content: @Composable () -> Unit) =
    Shot(name, theme) { compose, frame -> compose.setContent { frame(content) } }

// The sign-in fields hold their own text: typed in first, then the screen moves on to deriving the keys.
private fun signIn(name: String) = Shot(name, ThemeChoice.Dark) { compose, frame ->
    var state by mutableStateOf(SignInUiState())
    compose.setContent {
        frame { SignInScreen(state, onSubmit = { _, _ -> }, onCreateAccount = {}, onSwitchAccount = {}, onForgotPassword = {}) }
    }
    val fields = compose.onAllNodes(hasSetTextAction())
    fields[0].performTextInput("alice@example.com")
    fields[1].performTextInput("correct horse battery")
    state = SignInUiState(step = SignInStep.DerivingKeys)
}

/** The inbox and [message] side by side, split as the app splits a window this wide. */
private fun twoPane(name: String, theme: ThemeChoice, inbox: InboxUiState, message: MessageUiState) = screen(name, theme) {
    BoxWithConstraints {
        val (list, selected) = reading(inbox, message)
        ListDetail(
            panes = checkNotNull(panes(maxWidth, null)),
            list = { Inbox(list, selected = selected) },
            detail = { Message(message, besideList = true) },
            empty = {},
        )
    }
}

private val phoneShots =
    listOf(
        screen("01-inbox", ThemeChoice.Dark) { Inbox(storeInbox) },
        screen("02-message", ThemeChoice.Dark) { Message(storeMessage) },
        screen("03-search", ThemeChoice.Dark) { Inbox(storeSearch) },
        screen("04-high-and-up", ThemeChoice.Dark) { Inbox(storeHighAndUp) },
        screen("05-urgent-message", ThemeChoice.Dark) { Message(storeUrgentMessage) },
        signIn("06-sign-in"),
        screen("07-empty-inbox", ThemeChoice.Dark) { Inbox(storeEmpty) },
        screen("08-inbox-light", ThemeChoice.Light) { Inbox(storeInbox) },
    )

private val tabletShots =
    listOf(
        twoPane("01-two-pane", ThemeChoice.Dark, storeInbox, storeMessage),
        twoPane("02-urgent", ThemeChoice.Dark, storeHighAndUp, storeUrgentMessage),
        twoPane("03-search", ThemeChoice.Dark, storeSearch, storeBackupMessage),
        signIn("04-sign-in"),
        twoPane("05-light", ThemeChoice.Light, storeInbox, storeMessage),
    )

/** Draws [shot] full screen and writes it to mobile/store/screenshots/[folder]. */
private fun ComposeContentTestRule.capture(shot: Shot, folder: String) {
    Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    shot.show(this) { content ->
        WhspTheme(shot.theme) {
            Box(Modifier.fillMaxSize().background(WhspTheme.colors.bgCanvas)) { content() }
        }
    }
    waitForIdle()
    onRoot().captureRoboImage("../store/screenshots/$folder/${shot.name}.png")
}

/**
 * The store listings' screenshots, plain screens in their order, written to mobile/store/screenshots (git-ignored, never pinned or
 * committed): drawn with `-Proborazzi.test.record=true` and framed by mobile/store/frames. The phone's is a 360 x 800 dp phone at
 * 3x (1080 x 2400), the layout the screen tests pin; the iPhone's frame shows the same one.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class StoreScreenshotTest(private val shot: Shot) {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `each store screenshot is drawn`() = compose.capture(shot, "phone")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun parameters(): List<Array<Any>> = phoneShots.map { arrayOf(it) }
    }
}

/** The Android tablet's: a 1280 x 800 dp landscape tablet at 2x, less the 24 dp status bar its frame draws (2560 x 1552). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w1280dp-h776dp-xhdpi")
class StoreTabletScreenshotTest(private val shot: Shot) {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `each store tablet screenshot is drawn`() = compose.capture(shot, "tablet")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun parameters(): List<Array<Any>> = tabletShots.map { arrayOf(it) }
    }
}

/** The iPad's: a 13" iPad in landscape (1376 x 1032 pt) at 2x, less the 24 pt status bar its frame draws (2752 x 2016). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w1376dp-h1008dp-xhdpi")
class StoreIpadScreenshotTest(private val shot: Shot) {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `each store ipad screenshot is drawn`() = compose.capture(shot, "ipad")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun parameters(): List<Array<Any>> = tabletShots.map { arrayOf(it) }
    }
}

/**
 * The iPhone Duo's, open: its inner screen in landscape at 3x (951 x 669 pt, the 2853 x 2007 the App Store asks for), less the
 * 32 pt status bar its frame draws (2853 x 1911). The first three of the tablet's, two panes as on any window this wide.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w951dp-h637dp-xxhdpi")
class StoreDuoScreenshotTest(private val shot: Shot) {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `each store duo screenshot is drawn`() = compose.capture(shot, "duo")

    companion object {
        private const val SHOTS = 3

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun parameters(): List<Array<Any>> = tabletShots.take(SHOTS).map { arrayOf(it) }
    }
}
