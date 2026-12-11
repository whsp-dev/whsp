package dev.whsp.ui.screens

import android.os.LocaleList
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import dev.whsp.ui.about.AboutUiState
import dev.whsp.ui.account.DeleteAccountUiState
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.inbox.NotificationAsk
import dev.whsp.ui.recovery.RecoveryKeyUiState
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_invalid_credentials
import dev.whsp.ui.settings.SettingsUiState
import dev.whsp.ui.signin.SignInUiState
import dev.whsp.ui.signup.SignUpUiState
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import java.util.TimeZone

/** Each main screen in German at phone width (360 dp), to catch clipped labels and awkward wraps early. */
private val germanScreens: Map<String, @Composable () -> Unit> = mapOf(
    "sign-in" to { SignIn(SignInUiState()) },
    "sign-in-refused" to { SignIn(SignInUiState(error = UiMessage(Res.string.error_invalid_credentials))) },
    "unlock-expired" to { SignIn(SignInUiState(lockedEmail = SAMPLE_EMAIL, expired = true)) },
    "sign-up" to { SignUp(SignUpUiState.Ready()) },
    "recovery-key" to { Recovery(RecoveryKeyUiState(SAMPLE_EMAIL, SAMPLE_RECOVERY_KEY)) },
    "inbox" to { Inbox(inboxList) },
    "inbox-empty" to { Inbox(inboxEmpty) },
    "inbox-notifications" to { Inbox(inboxList, NotificationAsk.Ask) },
    "inbox-no-topics" to { Inbox(inboxNoTopics) },
    "inbox-search" to { Inbox(inboxSearch) },
    "inbox-search-paused" to { Inbox(inboxSearchPaused) },
    "message" to { Message(messageOpen) },
    "message-gone" to { Message(messageGone) },
    "topics" to { Topics(topicsList) },
    "topic" to { Topic(topicOpen) },
    "topic-webhook" to { Topic(topicWebhook) },
    "topic-webhook-new-url-confirm" to { NewUrlConfirm() },
    "topics-add-sheet-ways" to { AddSheet(webhook = true) },
    "settings" to { Settings(SettingsUiState(SAMPLE_EMAIL, "whsp.dev", ThemeChoice.System, "0.1.0")) },
    "about" to { About(AboutUiState("0.1.0", "b1f5c85a0e", SAMPLE_LIBRARIES)) },
    "delete-account" to { DeleteAccount(DeleteAccountUiState(SAMPLE_EMAIL)) },
    "update" to { Update(updateFromPlay) },
)

/**
 * Pins the main screens in German in both themes at 360 dp against src/androidHostTest/screenshots/screens-de, so long words
 * that clip or wrap badly fail fast.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "de-w360dp-h800dp-xhdpi")
class GermanScreenScreenshotTest(private val screen: String, private val theme: ThemeChoice) {
    private lateinit var previousLocale: Locale
    private lateinit var previousLocaleList: LocaleList
    private lateinit var previousTimeZone: TimeZone

    @Before
    fun setGermanEnvironment() {
        Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        previousLocale = Locale.getDefault()
        previousLocaleList = LocaleList.getDefault()
        previousTimeZone = TimeZone.getDefault()
        Locale.setDefault(Locale.GERMAN)
        LocaleList.setDefault(LocaleList(Locale.GERMAN))
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun restoreEnvironment() {
        TimeZone.setDefault(previousTimeZone)
        LocaleList.setDefault(previousLocaleList)
        Locale.setDefault(previousLocale)
    }

    @Test
    fun `each german screen looks as pinned`() {
        captureRoboImage("src/androidHostTest/screenshots/screens-de/$screen-${theme.name.lowercase()}.png") {
            WhspTheme(theme) {
                Box(Modifier.fillMaxSize().background(WhspTheme.colors.bgCanvas)) { germanScreens.getValue(screen)() }
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun parameters(): List<Array<Any>> = germanScreens.keys.flatMap { screen -> listOf(ThemeChoice.Light, ThemeChoice.Dark).map { arrayOf(screen, it) } }
    }
}
