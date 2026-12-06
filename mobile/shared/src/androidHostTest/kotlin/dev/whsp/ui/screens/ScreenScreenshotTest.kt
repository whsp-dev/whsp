package dev.whsp.ui.screens

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import dev.whsp.data.Licence
import dev.whsp.data.SignInStep
import dev.whsp.data.ThirdPartyLibrary
import dev.whsp.ui.about.AboutScreen
import dev.whsp.ui.about.AboutUiState
import dev.whsp.ui.account.DeleteAccountScreen
import dev.whsp.ui.account.DeleteAccountUiState
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.inbox.NotificationAsk
import dev.whsp.ui.recovery.CONFIRM_CHARS
import dev.whsp.ui.recovery.RecoveryKeyScreen
import dev.whsp.ui.recovery.RecoveryKeyUiState
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_invalid_credentials
import dev.whsp.ui.resources.error_invalid_password
import dev.whsp.ui.resources.error_unreachable
import dev.whsp.ui.resources.recovery_confirm_wrong
import dev.whsp.ui.settings.SettingsScreen
import dev.whsp.ui.settings.SettingsUiState
import dev.whsp.ui.signin.SignInScreen
import dev.whsp.ui.signin.SignInUiState
import dev.whsp.ui.signup.SignUpScreen
import dev.whsp.ui.signup.SignUpUiState
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.TimeZone

private const val EMAIL = "alice@example.com"
private const val RECOVERY_KEY = "whsp_rec_Hs4mmCQkMVSrKLokmdetwfXz0_DUhw6SCwQPFeNm2k0"

/** Each screen in each state worth seeing, by name: what [ScreenScreenshotTest] pins. */
private val screens: Map<String, @Composable () -> Unit> = mapOf(
    "sign-in" to { SignIn(SignInUiState()) },
    "sign-in-refused" to { SignIn(SignInUiState(error = UiMessage(Res.string.error_invalid_credentials))) },
    "sign-in-deriving" to { SignIn(SignInUiState(step = SignInStep.DerivingKeys)) },
    "unlock-expired" to { SignIn(SignInUiState(lockedEmail = EMAIL, expired = true)) },
    "sign-in-deleted" to { SignIn(SignInUiState(deleted = true)) },
    "sign-up" to { SignUp(SignUpUiState.Ready()) },
    "sign-up-checking" to { SignUp(SignUpUiState.Ready(step = SignInStep.Checking)) },
    "sign-up-loading" to { SignUp(SignUpUiState.Loading) },
    "sign-up-unreachable" to { SignUp(SignUpUiState.Error(UiMessage(Res.string.error_unreachable))) },
    "sign-up-closed" to { SignUp(SignUpUiState.Closed) },
    "recovery-key" to { Recovery(RecoveryKeyUiState(EMAIL, RECOVERY_KEY)) },
    "recovery-key-wrong" to {
        Recovery(RecoveryKeyUiState(EMAIL, RECOVERY_KEY, UiMessage(Res.string.recovery_confirm_wrong, listOf(CONFIRM_CHARS.toString()))))
    },
    "inbox" to { Inbox(inboxList) },
    "inbox-empty" to { Inbox(inboxEmpty) },
    "inbox-notifications" to { Inbox(inboxList, NotificationAsk.Ask) },
    "inbox-notifications-settings" to { Inbox(inboxEmpty, NotificationAsk.Settings) },
    "inbox-no-topics" to { Inbox(inboxNoTopics) },
    "inbox-search" to { Inbox(inboxSearch) },
    "message" to { Message(messageOpen) },
    "message-gone" to { Message(messageGone) },
    "message-untitled" to { Message(messageUntitled) },
    "message-deleting" to { Message(messageDeleting) },
    "message-refused" to { Message(messageRefused) },
    "settings" to { Settings(SettingsUiState(EMAIL, "whsp.dev", ThemeChoice.System, "0.1.0")) },
    "about" to { About(AboutUiState("0.1.0", "b1f5c85a0e", LIBRARIES)) },
    "about-reading" to { About(AboutUiState("0.1.0", "b1f5c85a0e")) },
    "delete-account" to { DeleteAccount(DeleteAccountUiState(EMAIL)) },
    "delete-account-wrong" to { DeleteAccount(DeleteAccountUiState(EMAIL, error = UiMessage(Res.string.error_invalid_password))) },
)

private val apache = Licence("The Apache License, Version 2.0", "https://www.apache.org/licenses/LICENSE-2.0.txt")
private val LIBRARIES = listOf(
    ThirdPartyLibrary("androidx.activity:activity", "Activity", "1.13.0", listOf(apache)),
    ThirdPartyLibrary("io.insert-koin:koin-core", "Koin", "4.2.2", listOf(apache)),
    ThirdPartyLibrary("io.ktor:ktor-client-core", "Ktor client", "3.6.2", listOf(apache)),
    ThirdPartyLibrary("com.composables:compose-unstyled", "Compose Unstyled", "1.49.1", listOf(Licence("MIT", "https://opensource.org/license/mit"))),
)

@Composable
private fun Settings(state: SettingsUiState) = SettingsScreen(
    state,
    notificationsOn = true,
    onBack = {},
    onTheme = {},
    onNotifications = {},
    onAbout = {},
    onLock = {},
    onSignOut = {},
    onDeleteAccount = {},
)

@Composable
private fun About(state: AboutUiState) = AboutScreen(state, onBack = {}, onLicence = {})

@Composable
private fun DeleteAccount(state: DeleteAccountUiState) = DeleteAccountScreen(state, onBack = {}, onDelete = {}, onReadMore = {})

@Composable
private fun SignIn(state: SignInUiState) = SignInScreen(state, onSubmit = { _, _ -> }, onCreateAccount = {}, onSwitchAccount = {}, onForgotPassword = {})

@Composable
private fun SignUp(state: SignUpUiState) = SignUpScreen(state, onSubmit = { _, _ -> }, onHumanCheck = {}, onRetry = {}, onSignIn = {})

@Composable
private fun Recovery(state: RecoveryKeyUiState) = RecoveryKeyScreen(state, onConfirm = {})

/**
 * Pins every screen in both themes against src/androidHostTest/screenshots/screens (as CatalogueScreenshotTest pins the
 * components). The human check isn't drawn: it is a WebView, which Robolectric can't render.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class ScreenScreenshotTest(private val screen: String, private val theme: ThemeChoice) {
    @Before
    fun removeAnimations() {
        Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        // Times and days are drawn in the phone's zone: pinned, so the screenshots don't move with the machine's.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @Test
    fun `each screen looks as pinned`() {
        captureRoboImage("src/androidHostTest/screenshots/screens/$screen-${theme.name.lowercase()}.png") {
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
