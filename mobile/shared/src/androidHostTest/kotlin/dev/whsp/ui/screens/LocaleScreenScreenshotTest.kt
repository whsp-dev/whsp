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
import dev.whsp.ui.recovery.RecoveryKeyUiState
import dev.whsp.ui.settings.SettingsUiState
import dev.whsp.ui.signin.SignInUiState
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

private val spotScreens: Map<String, @Composable () -> Unit> = mapOf(
    "sign-in" to { SignIn(SignInUiState()) },
    "recovery-key" to { Recovery(RecoveryKeyUiState(SAMPLE_EMAIL, SAMPLE_RECOVERY_KEY)) },
    "inbox" to { Inbox(inboxList) },
    "inbox-search" to { Inbox(inboxSearch) },
    "topic" to { Topic(topicOpen) },
    "topic-webhook" to { Topic(topicWebhook) },
    "topics-add-sheet-ways" to { AddSheet(webhook = true) },
    "settings" to { Settings(SettingsUiState(SAMPLE_EMAIL, "whsp.dev", ThemeChoice.System, "0.1.0")) },
    "about" to { About(AboutUiState("0.1.0", "b1f5c85a0e", SAMPLE_LIBRARIES)) },
    "update" to { Update(updateFromPlay) },
)

private val commonScreens = listOf("recovery-key", "inbox-search", "settings", "about")
private val fullScreens = listOf("sign-in", "recovery-key", "inbox", "inbox-search", "settings", "about", "topic-webhook", "topics-add-sheet-ways", "update")

private val localeCases: List<Pair<String, List<String>>> = listOf(
    "nl" to fullScreens,
    "fr" to commonScreens,
    "es" to commonScreens,
    "pt" to commonScreens,
    "it" to commonScreens,
    "pl" to fullScreens,
    "tr" to commonScreens,
    "ru" to fullScreens,
    "uk" to fullScreens,
    "ja" to fullScreens + "topic",
    "ko" to fullScreens,
    "b+zh+Hans" to fullScreens,
)

/**
 * Pins spot screens across Wave 4A/4B locales in both themes at 360 dp against src/androidHostTest/screenshots/screens-<loc>,
 * catching clipped labels and awkward wraps early.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class LocaleScreenScreenshotTest(
    private val localeFolder: String,
    private val languageTag: String,
    private val screen: String,
    private val theme: ThemeChoice,
) {
    private lateinit var previousLocale: Locale
    private lateinit var previousLocaleList: LocaleList
    private lateinit var previousTimeZone: TimeZone

    @Before
    fun setLocaleEnvironment() {
        Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        previousLocale = Locale.getDefault()
        previousLocaleList = LocaleList.getDefault()
        previousTimeZone = TimeZone.getDefault()
        RuntimeEnvironment.setQualifiers("$localeFolder-w360dp-h800dp-xhdpi")
        val locale = Locale.forLanguageTag(languageTag)
        Locale.setDefault(locale)
        LocaleList.setDefault(LocaleList(locale))
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun restoreEnvironment() {
        TimeZone.setDefault(previousTimeZone)
        LocaleList.setDefault(previousLocaleList)
        Locale.setDefault(previousLocale)
    }

    @Test
    fun `each spot screen looks as pinned`() {
        val screenshotFolder = if (localeFolder == "b+zh+Hans") languageTag else localeFolder
        captureRoboImage("src/androidHostTest/screenshots/screens-$screenshotFolder/$screen-${theme.name.lowercase()}.png") {
            WhspTheme(theme) {
                Box(Modifier.fillMaxSize().background(WhspTheme.colors.bgCanvas)) { spotScreens.getValue(screen)() }
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {2} {3}")
        fun parameters(): List<Array<Any>> = localeCases.flatMap { (folder, screens) ->
            val tag =
                when (folder) {
                    "pt" -> "pt-BR"
                    "b+zh+Hans" -> "zh-Hans"
                    else -> folder
                }
            screens.flatMap { screen ->
                listOf(ThemeChoice.Light, ThemeChoice.Dark).map { theme ->
                    arrayOf(folder, tag, screen, theme)
                }
            }
        }
    }
}
