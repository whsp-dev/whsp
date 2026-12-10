package dev.whsp.ui.store

import android.os.LocaleList
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import dev.whsp.core.WhspProtocol
import dev.whsp.ui.app.ListDetail
import dev.whsp.ui.app.panes
import dev.whsp.ui.inbox.InboxUiState
import dev.whsp.ui.message.MessageUiState
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.send_title
import dev.whsp.ui.screens.Inbox
import dev.whsp.ui.screens.Message
import dev.whsp.ui.screens.OverSheet
import dev.whsp.ui.screens.Topic
import dev.whsp.ui.screens.Topics
import dev.whsp.ui.signin.SignInScreen
import dev.whsp.ui.signin.SignInUiState
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import dev.whsp.ui.topic.DEFAULT_PRIORITY
import dev.whsp.ui.topic.SendTestForm
import dev.whsp.ui.topic.lifetimesUpTo
import org.jetbrains.compose.resources.stringResource
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale
import java.util.TimeZone

/** One screenshot for the store listing: its file [name] (its place in the order first), the [theme] and how to show it. */
class Shot internal constructor(
    val name: String,
    internal val theme: ThemeChoice,
    internal val show: (ComposeContentTestRule, StoreSamples, @Composable (@Composable () -> Unit) -> Unit) -> Unit,
) {
    override fun toString() = name
}

/** A language the store listings come in, from mobile/store/locales: its file's [code] and the [android] qualifier and [tag]. */
class StoreLocale(val code: String, val android: String, val tag: String) {
    override fun toString() = code
}

private val localesFolder = File("../store/locales")

// Read by hand: the runner lists its cases outside Robolectric, where Android's JSON classes are only stubs.
private val storeLocales: List<StoreLocale> by lazy {
    File(localesFolder, "locales.json").readLines()
        .mapNotNull { line -> ROW.find(line)?.destructured }
        .map { (code, android, tag) -> StoreLocale(code, android, tag) }
        .filter { File(localesFolder, "${it.code}.json").exists() }
}

private val ROW = Regex(""""code": "([^"]+)", "android": "([^"]+)", "tag": "([^"]+)"""")

private fun samples(locale: StoreLocale): StoreSamples {
    val file = JSONObject(File(localesFolder, "${locale.code}.json").readText())
    return StoreSamples(file.getJSONObject("samples"))
}

/** Switches the device to [locale] before the compose rule starts its activity, and back after. */
private class InLocale(private val locale: StoreLocale) : ExternalResource() {
    private val previousLocale = Locale.getDefault()
    private val previousList = LocaleList.getDefault()
    private val previousZone = TimeZone.getDefault()

    override fun before() {
        RuntimeEnvironment.setQualifiers("+${locale.android}")
        val java = Locale.forLanguageTag(locale.tag)
        Locale.setDefault(java)
        LocaleList.setDefault(LocaleList(java))
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    override fun after() {
        TimeZone.setDefault(previousZone)
        LocaleList.setDefault(previousList)
        Locale.setDefault(previousLocale)
    }
}

private fun screen(name: String, theme: ThemeChoice, content: @Composable (StoreSamples) -> Unit) =
    Shot(name, theme) { compose, samples, frame -> compose.setContent { frame { content(samples) } } }

// The sign-in fields hold their own text, so it's typed in.
private fun signIn(name: String) = Shot(name, ThemeChoice.Dark) { compose, _, frame ->
    compose.setContent {
        frame { SignInScreen(SignInUiState(), onSubmit = { _, _ -> }, onCreateAccount = {}, onSwitchAccount = {}, onForgotPassword = {}) }
    }
    val fields = compose.onAllNodes(hasSetTextAction())
    fields[0].performTextInput("alice@example.com")
    fields[1].performTextInput("correct horse battery")
}

/** The inbox and a message side by side, split as the app splits a window this wide. */
private fun twoPane(name: String, theme: ThemeChoice, inbox: (StoreSamples) -> InboxUiState, message: (StoreSamples) -> MessageUiState) =
    screen(name, theme) { samples ->
        BoxWithConstraints {
            val open = message(samples)
            val (list, selected) = reading(inbox(samples), open)
            ListDetail(
                panes = checkNotNull(panes(maxWidth, null)),
                list = { Inbox(list, selected = selected) },
                detail = { Message(open, besideList = true) },
                empty = {},
            )
        }
    }

/** Send a test over [behind], the backups topic, filled in and ready to go. */
@Composable
private fun SendTest(samples: StoreSamples, behind: @Composable () -> Unit) {
    OverSheet(behind, stringResource(Res.string.send_title, samples.topic.name)) {
        SendTestForm(
            remember { TextFieldState(samples.sendTitle) },
            remember { TextFieldState(samples.sendBody) },
            DEFAULT_PRIORITY,
            lifetimes = lifetimesUpTo(WhspProtocol.MAX_TTL_SECONDS),
            ttl = WhspProtocol.DEFAULT_TTL_SECONDS,
            busy = false,
            sent = false,
            justSent = false,
            error = null,
            onPriority = {},
            onTtl = {},
            onSubmit = {},
        )
    }
}

/** Topics and one of them side by side, as [twoPane] splits the inbox and a message. */
@Composable
private fun TopicsBesideTopic(samples: StoreSamples) {
    BoxWithConstraints {
        ListDetail(
            panes = checkNotNull(panes(maxWidth, null)),
            list = { Topics(samples.topicList, selected = samples.backupsId) },
            detail = { Topic(samples.topic, besideList = true) },
            empty = {},
        )
    }
}

private val phoneShots =
    listOf(
        screen("01-inbox", ThemeChoice.Dark) { Inbox(it.inbox) },
        screen("02-topics", ThemeChoice.Dark) { Topics(it.topicList) },
        screen("03-topic", ThemeChoice.Dark) { Topic(it.topic) },
        screen("04-send-test", ThemeChoice.Dark) { SendTest(it) { Topic(it.topic) } },
        screen("05-urgent-message", ThemeChoice.Dark) { Message(it.urgentMessage) },
        screen("06-message", ThemeChoice.Dark) { Message(it.message) },
        screen("07-search", ThemeChoice.Dark) { Inbox(it.search) },
        screen("08-high-and-up", ThemeChoice.Dark) { Inbox(it.highAndUp) },
        signIn("09-sign-in"),
        screen("10-inbox-light", ThemeChoice.Light) { Inbox(it.inbox) },
    )

private val tabletShots =
    listOf(
        twoPane("01-two-pane", ThemeChoice.Dark, { it.inbox }, { it.message }),
        screen("02-topics", ThemeChoice.Dark) { TopicsBesideTopic(it) },
        screen("03-send-test", ThemeChoice.Dark) { SendTest(it) { TopicsBesideTopic(it) } },
        twoPane("04-urgent", ThemeChoice.Dark, { it.highAndUp }, { it.urgentMessage }),
        twoPane("05-search", ThemeChoice.Dark, { it.search }, { it.backupMessage }),
        signIn("06-sign-in"),
        twoPane("07-light", ThemeChoice.Light, { it.inbox }, { it.message }),
    )

private fun cases(shots: List<Shot>): List<Array<Any>> = storeLocales.flatMap { locale -> shots.map { arrayOf<Any>(locale, it) } }

/** Draws [shot] full screen in [locale] and writes it to mobile/store/screenshots/<locale>/[folder]. */
private fun ComposeContentTestRule.capture(locale: StoreLocale, shot: Shot, folder: String) {
    Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    shot.show(this, samples(locale)) { content ->
        WhspTheme(shot.theme) {
            Box(Modifier.fillMaxSize().background(WhspTheme.colors.bgCanvas)) { content() }
        }
    }
    waitForIdle()
    onRoot().captureRoboImage("../store/screenshots/${locale.code}/$folder/${shot.name}.png")
}

/**
 * The store listings' screenshots, plain screens in their order and each language, written to mobile/store/screenshots
 * (git-ignored, never pinned or committed): drawn with `--rerun -Proborazzi.test.record=true` (Gradle doesn't see the locale files change) and
 * framed by mobile/store/frames. The
 * phone's is a 360 x 800 dp phone at 3x (1080 x 2400), the layout the screen tests pin; the iPhone's frame shows the same one.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class StoreScreenshotTest(private val locale: StoreLocale, private val shot: Shot) {
    private val compose = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(InLocale(locale)).around(compose)

    @Test
    fun `each store screenshot is drawn`() = compose.capture(locale, shot, "phone")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun parameters(): List<Array<Any>> = cases(phoneShots)
    }
}

/** The Android tablet's: a 1280 x 800 dp landscape tablet at 2x, less the 24 dp status bar its frame draws (2560 x 1552). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w1280dp-h776dp-xhdpi")
class StoreTabletScreenshotTest(private val locale: StoreLocale, private val shot: Shot) {
    private val compose = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(InLocale(locale)).around(compose)

    @Test
    fun `each store tablet screenshot is drawn`() = compose.capture(locale, shot, "tablet")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun parameters(): List<Array<Any>> = cases(tabletShots)
    }
}

/** The Android foldable's, open: an 852 x 883 dp inner screen, less the 24 dp status bar its frame draws, two panes. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w852dp-h859dp-390dpi")
class StoreFoldableScreenshotTest(private val locale: StoreLocale, private val shot: Shot) {
    private val compose = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(InLocale(locale)).around(compose)

    @Test
    fun `each store foldable screenshot is drawn`() = compose.capture(locale, shot, "foldable")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun parameters(): List<Array<Any>> = cases(tabletShots)
    }
}

/** The iPad's: a 13" iPad in landscape (1376 x 1032 pt) at 2x, less the 24 pt status bar its frame draws (2752 x 2016). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w1376dp-h1008dp-xhdpi")
class StoreIpadScreenshotTest(private val locale: StoreLocale, private val shot: Shot) {
    private val compose = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(InLocale(locale)).around(compose)

    @Test
    fun `each store ipad screenshot is drawn`() = compose.capture(locale, shot, "ipad")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun parameters(): List<Array<Any>> = cases(tabletShots)
    }
}

/**
 * The iPhone Duo's, open: its inner screen in landscape at 3x (951 x 669 pt, the 2853 x 2007 the App Store asks for), less the
 * 32 pt status bar its frame draws (2853 x 1911). The first three of the tablet's, two panes as on any window this wide.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w951dp-h637dp-xxhdpi")
class StoreDuoScreenshotTest(private val locale: StoreLocale, private val shot: Shot) {
    private val compose = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(InLocale(locale)).around(compose)

    @Test
    fun `each store duo screenshot is drawn`() = compose.capture(locale, shot, "duo")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun parameters(): List<Array<Any>> = cases(tabletShots.take(3))
    }
}
