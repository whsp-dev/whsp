package dev.whsp.ui.screens

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import dev.whsp.data.Licence
import dev.whsp.data.OWN_LICENCE
import dev.whsp.data.SignInStep
import dev.whsp.data.ThirdPartyLibrary
import dev.whsp.data.UpdateNeed
import dev.whsp.data.UpdateSource
import dev.whsp.ui.about.AboutScreen
import dev.whsp.ui.about.AboutUiState
import dev.whsp.ui.account.DeleteAccountScreen
import dev.whsp.ui.account.DeleteAccountUiState
import dev.whsp.ui.changes.ChangesScreen
import dev.whsp.ui.changes.ChangesUiState
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.devices.DevicesUiState
import dev.whsp.ui.inbox.DevicesFull
import dev.whsp.ui.inbox.NotificationAsk
import dev.whsp.ui.licence.LicenceScreen
import dev.whsp.ui.licence.LicenceText
import dev.whsp.ui.licence.LicenceUiState
import dev.whsp.ui.recovery.CONFIRM_CHARS
import dev.whsp.ui.recovery.RecoveryKeyScreen
import dev.whsp.ui.recovery.RecoveryKeyUiState
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_invalid_credentials
import dev.whsp.ui.resources.error_invalid_password
import dev.whsp.ui.resources.error_unreachable
import dev.whsp.ui.resources.recovery_confirm_wrong
import dev.whsp.ui.resources.sign_in_email_required
import dev.whsp.ui.resources.sign_in_password_required
import dev.whsp.ui.settings.PlanItem
import dev.whsp.ui.settings.SettingsScreen
import dev.whsp.ui.settings.SettingsUiState
import dev.whsp.ui.signin.SignInScreen
import dev.whsp.ui.signin.SignInUiState
import dev.whsp.ui.signup.SignUpScreen
import dev.whsp.ui.signup.SignUpUiState
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import dev.whsp.ui.update.UpdateScreen
import dev.whsp.ui.update.UpdateUiState
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.TimeZone

internal const val SAMPLE_EMAIL = "alice@example.com"
internal const val SAMPLE_RECOVERY_KEY = "whsp_rec_Hs4mmCQkMVSrKLokmdetwfXz0_DUhw6SCwQPFeNm2k0"

/** Each screen in each state worth seeing, by name: what [ScreenScreenshotTest] pins. */
private val screens: Map<String, @Composable () -> Unit> = mapOf(
    "sign-in" to { SignIn(SignInUiState()) },
    "sign-in-empty" to {
        SignIn(
            SignInUiState(
                emailError = UiMessage(Res.string.sign_in_email_required),
                passwordError = UiMessage(Res.string.sign_in_password_required),
            ),
        )
    },
    "sign-in-refused" to { SignIn(SignInUiState(error = UiMessage(Res.string.error_invalid_credentials))) },
    "sign-in-deriving" to { SignIn(SignInUiState(step = SignInStep.DerivingKeys)) },
    "unlock-expired" to { SignIn(SignInUiState(lockedEmail = SAMPLE_EMAIL, expired = true)) },
    "sign-in-deleted" to { SignIn(SignInUiState(deleted = true)) },
    "sign-up" to { SignUp(SignUpUiState.Ready()) },
    "sign-up-checking" to { SignUp(SignUpUiState.Ready(step = SignInStep.Checking)) },
    "sign-up-loading" to { SignUp(SignUpUiState.Loading) },
    "sign-up-unreachable" to { SignUp(SignUpUiState.Error(UiMessage(Res.string.error_unreachable))) },
    "sign-up-closed" to { SignUp(SignUpUiState.Closed) },
    "recovery-key" to { Recovery(RecoveryKeyUiState(SAMPLE_EMAIL, SAMPLE_RECOVERY_KEY)) },
    "recovery-key-wrong" to {
        Recovery(RecoveryKeyUiState(SAMPLE_EMAIL, SAMPLE_RECOVERY_KEY, UiMessage(Res.string.recovery_confirm_wrong, listOf(CONFIRM_CHARS.toString()))))
    },
    "inbox" to { Inbox(inboxList) },
    "inbox-empty" to { Inbox(inboxEmpty) },
    "inbox-notifications" to { Inbox(inboxList, NotificationAsk.Ask) },
    "inbox-notifications-settings" to { Inbox(inboxEmpty, NotificationAsk.Settings) },
    "inbox-no-topics" to { Inbox(inboxNoTopics) },
    "inbox-muted" to { Inbox(inboxMuted) },
    "inbox-all-muted" to { Inbox(inboxAllMuted) },
    "inbox-search" to { Inbox(inboxSearch) },
    "inbox-search-paused" to { Inbox(inboxSearchPaused) },
    "message" to { Message(messageOpen) },
    "message-gone" to { Message(messageGone) },
    "message-untitled" to { Message(messageUntitled) },
    "message-webhook" to { Message(messageWebhook) },
    "message-delete-confirm" to { MessageConfirm(messageOpen) },
    "message-deleting" to { MessageConfirm(messageDeleting) },
    "message-refused" to { MessageConfirm(messageRefused) },
    "settings" to { Settings(SettingsUiState(SAMPLE_EMAIL, "whsp.dev", ThemeChoice.System, "0.1.0")) },
    "settings-devices" to { SettingsWithDevices(devicesRoom) },
    "settings-devices-no-limit" to { SettingsWithDevices(devicesNoLimit) },
    "settings-no-room-sheet" to { NoRoomOverSettings() },
    "devices" to { Devices(devicesRoom) },
    "devices-full" to { Devices(devicesFull) },
    "devices-remove-confirm" to { RemoveConfirm() },
    "devices-waiting" to { Devices(devicesWaiting) },
    "devices-no-limit" to { Devices(devicesNoLimit) },
    "devices-large-limit" to { Devices(devicesLarge) },
    "devices-loading" to { Devices(DevicesUiState.Loading) },
    "devices-unreachable" to { Devices(DevicesUiState.Error(UiMessage(Res.string.error_unreachable))) },
    "inbox-devices-full" to { Inbox(inboxList.copy(devicesFull = DevicesFull(3))) },
    "inbox-topics-gone" to { Inbox(inboxList.copy(goneTopics = listOf("nas", "ci"))) },
    "settings-plan" to { Settings(SettingsUiState(SAMPLE_EMAIL, "whsp.dev", ThemeChoice.System, "0.1.0", plan = samplePlan)) },
    "settings-plan-free" to { Settings(SettingsUiState(SAMPLE_EMAIL, "whsp.dev", ThemeChoice.System, "0.1.0", plan = sampleFreePlan)) },
    "settings-changes-unseen" to { Settings(SettingsUiState(SAMPLE_EMAIL, "whsp.dev", ThemeChoice.System, "0.1.0", changesUnseen = true)) },
    "about" to { About(AboutUiState("0.1.0", "b1f5c85a0e", SAMPLE_LIBRARIES)) },
    "changes-empty" to { ChangesScreen(ChangesUiState(emptyList(), emptySet()), onBack = {}) },
    "about-reading" to { About(AboutUiState("0.1.0", "b1f5c85a0e")) },
    "licence" to { LicencePage(LicenceUiState(unstyled, listOf(LicenceText("MIT", MIT_NOTICE)))) },
    "licence-notice" to { LicencePage(LicenceUiState(stdlib, listOf(LicenceText(null, KOTLIN_NOTICE), LicenceText(apache.name, APACHE_START)))) },
    "licence-own" to { LicencePage(LicenceUiState(whsp, listOf(LicenceText(POLYFORM, OWN_START)))) },
    "licence-linked" to { LicencePage(LicenceUiState(playServices, emptyList(), playServices.licences)) },
    "delete-account" to { DeleteAccount(DeleteAccountUiState(SAMPLE_EMAIL)) },
    "update" to { Update(updateFromPlay) },
    "update-app-store" to { Update(updateFromPlay.copy(source = UpdateSource.AppStore)) },
    "update-newer-vault" to { Update(UpdateUiState(UpdateNeed.NewerVault, "whsp.dev", "1.2.1", UpdateSource.Download)) },
    "topics" to { Topics(topicsList) },
    "topics-empty" to { Topics(topicsEmpty) },
    "topics-paused" to { Topics(topicsPaused) },
    "topics-not-carried" to { Topics(topicsNotCarried) },
    "topics-add-sheet" to { AddSheet() },
    "topics-add-sheet-busy" to { AddSheet(busy = true) },
    "topics-add-sheet-error" to { AddSheet(error = nameTaken) },
    "topics-add-sheet-webhook" to { AddSheet(webhook = true) },
    "topic" to { Topic(topicOpen) },
    "topic-muted" to { Topic(topicMuted) },
    "topic-delete-confirm" to { DeleteConfirm() },
    "topic-delete-refused" to { DeleteConfirm(error = UiMessage(Res.string.error_unreachable)) },
    "topic-gone" to { Topic(topicGone) },
    "topic-paused" to { Topic(topicPaused) },
    "topic-not-carried" to { Topic(topicNotCarried) },
    "topic-send-sheet" to { SendSheet() },
    "topic-send-sheet-busy" to { SendSheet(busy = true) },
    "topic-send-sheet-sent" to { SendSheet(sent = true) },
    "topic-webhook" to { Topic(topicWebhook) },
    "topic-webhook-new-url" to { Topic(topicWebhookRenewed) },
    "topic-webhook-new-url-confirm" to { NewUrlConfirm() },
    "topic-webhook-no-url" to { Topic(topicWebhookNoUrl) },
    "topic-webhook-send-sheet-sent" to { SendSheet(sent = true, webhook = true) },
    "delete-account-renews" to { DeleteAccount(DeleteAccountUiState(SAMPLE_EMAIL, renews = true)) },
    "topic-webhook-service-sheet" to { ServiceSheet() },
    "delete-account-wrong" to { DeleteAccount(DeleteAccountUiState(SAMPLE_EMAIL, passwordError = UiMessage(Res.string.error_invalid_password))) },
)

private val apache = Licence("The Apache License, Version 2.0", "https://www.apache.org/licenses/LICENSE-2.0.txt")
internal val SAMPLE_LIBRARIES = listOf(
    ThirdPartyLibrary("androidx.activity:activity", "Activity", "1.13.0", listOf(apache)),
    ThirdPartyLibrary("io.insert-koin:koin-core", "Koin", "4.2.2", listOf(apache)),
    ThirdPartyLibrary("io.ktor:ktor-client-core", "Ktor client", "3.6.2", listOf(apache)),
    ThirdPartyLibrary("com.composables:compose-unstyled", "Compose Unstyled", "1.49.1", listOf(Licence("MIT", "https://opensource.org/license/mit"))),
    ThirdPartyLibrary("inter", "Inter", "", listOf(Licence("SIL Open Font License 1.1")), "inter-OFL.txt"),
)

private val unstyled =
    ThirdPartyLibrary("com.composables:compose-unstyled", "Compose Unstyled", "1.49.1", listOf(Licence("MIT")), "compose-unstyled-LICENSE.txt")
private val stdlib = ThirdPartyLibrary("org.jetbrains.kotlin:kotlin-stdlib", "Kotlin Stdlib", "2.3.0", listOf(apache), "kotlin-NOTICE.txt")
private const val POLYFORM = "PolyForm Strict License 1.0.0"
private val whsp = ThirdPartyLibrary(OWN_LICENCE, "whsp", "", listOf(Licence(POLYFORM)), "whsp-LICENSE.txt")
private val playServices = ThirdPartyLibrary(
    "com.google.android.gms:play-services-base",
    "play-services-base",
    "18.9.0",
    listOf(Licence("Android Software Development Kit License", "https://developer.android.com/studio/terms.html")),
)

// The texts as the screen gets them, laid out for a phone (dev.whsp.data.reflowLicence).
private const val MIT_NOTICE =
    "MIT License\n\nCopyright (c) 2026 Composable Horizons\n\nPermission is hereby granted, free of charge, to any person obtaining a " +
        "copy of this software and associated documentation files (the \"Software\"), to deal in the Software without restriction, " +
        "including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of " +
        "the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:\n\n" +
        "The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software."
private const val OWN_START =
    "whsp is licensed under the PolyForm Strict License 1.0.0, given in full below, with the additional permissions that come " +
        "first. Third-party code in this repository keeps its own licence, credited with it: the web build's " +
        "`third-party-licences.txt`, the CLI's `THIRD-PARTY-LICENCES.txt`, the apps' About screen and the files under `web/licences/` " +
        "and `cli/licences/`.\n\n# Additional Permissions\n\nThe licensor grants you these permissions on top of the PolyForm Strict " +
        "License 1.0.0 below. They narrow nothing that license allows. Everything they don't mention stays under its terms, including " +
        "Acceptance, Violations and No Liability."
private const val KOTLIN_NOTICE = "Kotlin Compiler\nCopyright 2010-2024 JetBrains s.r.o and respective authors and developers"
private const val APACHE_START =
    "Apache License Version 2.0, January 2004 https://www.apache.org/licenses/\n\nTERMS AND CONDITIONS FOR USE, REPRODUCTION, AND " +
        "DISTRIBUTION\n\n1. Definitions.\n\n\"License\" shall mean the terms and conditions for use, reproduction, and distribution as " +
        "defined by Sections 1 through 9 of this document."

/** A Pro plan that renews, well within its caps. */
internal val samplePlan = PlanItem(
    pro = true,
    topicCount = 7,
    maxTopicCount = 100,
    todayMessageCount = 132,
    maxDailyMessageCount = 5000,
    endsAtMs = NOW + 24 * 86_400_000L,
    renews = true,
)

/** The free plan, at its topic cap. */
internal val sampleFreePlan = PlanItem(pro = false, topicCount = 5, maxTopicCount = 5, todayMessageCount = 41, maxDailyMessageCount = 250)

@Composable
internal fun Settings(state: SettingsUiState) = SettingsScreen(
    state,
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

@Composable
internal fun About(state: AboutUiState) = AboutScreen(state, onBack = {}, onLibrary = {})

@Composable
internal fun LicencePage(state: LicenceUiState) = LicenceScreen(state, onBack = {}, onLink = {})

@Composable
internal fun DeleteAccount(state: DeleteAccountUiState) = DeleteAccountScreen(state, onBack = {}, onDelete = {}, onReadMore = {})

@Composable
internal fun SignIn(state: SignInUiState) = SignInScreen(state, onSubmit = { _, _ -> }, onCreateAccount = {}, onSwitchAccount = {}, onForgotPassword = {})

@Composable
internal fun SignUp(state: SignUpUiState) = SignUpScreen(state, onSubmit = { _, _ -> }, onHumanCheck = {}, onRetry = {}, onSignIn = {})

@Composable
internal fun Recovery(state: RecoveryKeyUiState) = RecoveryKeyScreen(state, onConfirm = {})

/** Update whsp as an Android app from Play sees it, too old for whsp.dev's minimum. */
internal val updateFromPlay = UpdateUiState(UpdateNeed.Server("1.3.0"), "whsp.dev", "1.2.1", UpdateSource.GooglePlay)

@Composable
internal fun Update(state: UpdateUiState) = UpdateScreen(state, onUpdate = {})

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
