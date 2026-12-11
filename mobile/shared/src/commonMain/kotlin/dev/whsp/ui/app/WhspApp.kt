package dev.whsp.ui.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillManager
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import dev.whsp.data.AppSettings
import dev.whsp.data.AppUpdate
import dev.whsp.data.InboxSync
import dev.whsp.data.Session
import dev.whsp.ui.about.AboutRoute
import dev.whsp.ui.account.DeleteAccountRoute
import dev.whsp.ui.changes.ChangesRoute
import dev.whsp.ui.components.brand.LocalCursorStill
import dev.whsp.ui.components.modifier.ClearFocusOnTap
import dev.whsp.ui.components.platform.SystemBars
import dev.whsp.ui.components.platform.rememberVerticalFold
import dev.whsp.ui.components.platform.rememberWebUriHandler
import dev.whsp.ui.devices.DevicesRoute
import dev.whsp.ui.inbox.InboxRoute
import dev.whsp.ui.licence.LicenceRoute
import dev.whsp.ui.message.MessageRoute
import dev.whsp.ui.message.NoMessageOpen
import dev.whsp.ui.recovery.RecoveryKeyRoute
import dev.whsp.ui.settings.SettingsRoute
import dev.whsp.ui.signin.SignInRoute
import dev.whsp.ui.signup.SignUpRoute
import dev.whsp.ui.theme.WhspTheme
import dev.whsp.ui.topic.NoTopicOpen
import dev.whsp.ui.topic.TopicRoute
import dev.whsp.ui.topics.TopicsRoute
import dev.whsp.ui.update.UpdateRoute
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private val backStackConfiguration = SavedStateConfiguration { serializersModule = appKeys }

/**
 * The app, in the theme picked in Settings (the system's by default, followed as it changes). The [Session] picks the [Gate];
 * each gate has its own back stack of [AppKey]s, starting at its first screen, and the app fades from one to the next (signed in,
 * locked, the recovery key saved). Within one, screens move as Android's own do. Links to the web open in a Custom Tab. An app too
 * old for its server or its vault shows Update whsp in place of all of it, asking the server at launch and each time it comes to
 * the front ([AppUpdate]).
 */
@Composable
fun WhspApp(
    modifier: Modifier = Modifier,
    session: Session = koinInject(),
    settings: AppSettings = koinInject(),
    sync: InboxSync = koinInject(),
    update: AppUpdate = koinInject(),
) {
    val theme by settings.theme.collectAsStateWithLifecycle()
    val checks = rememberCoroutineScope()
    LifecycleStartEffect(update) {
        val check = checks.launch { update.check() }
        onStopOrDispose { check.cancel() }
    }
    // The account socket runs while the app is showing (docs/MOBILE.md, A3); in the background, pushes wake it (A6).
    LifecycleStartEffect(sync) {
        sync.foreground = true
        onStopOrDispose { sync.foreground = false }
    }
    SystemBars(theme)
    WhspTheme(theme) {
        CompositionLocalProvider(LocalUriHandler provides rememberWebUriHandler()) {
            val state by session.state.collectAsStateWithLifecycle()
            val need by update.need.collectAsStateWithLifecycle()
            ClearFocusOnTap(modifier) {
                AnimatedContent(
                    targetState = if (need != null) Gate.Update else state.gate(),
                    modifier = Modifier.fillMaxSize().background(WhspTheme.colors.bgCanvas),
                    transitionSpec = { switchPart() },
                ) { gate ->
                    val root = gate.root
                    when {
                        gate == Gate.Update -> UpdateRoute()
                        root == null -> Box(Modifier.fillMaxSize())
                        else -> GateScreens(root)
                    }
                }
            }
        }
    }
}

/**
 * One gate's screens: a back stack from [root], each entry with its own saved state and ViewModels. Signed in, a message a
 * notification asked to open ([OpenRequests]) goes on top, or, on a wide window, beside the inbox ([openRequestedMessage]). On a
 * wide window the inbox and a message share the screen ([ListDetailStrategy]): the stack is the same, so turning or folding the
 * device keeps the open message open. A message or topic hides its back arrow only while its list is beside it ([below]).
 */
@Composable
private fun GateScreens(root: AppKey, requests: OpenRequests = koinInject()) {
    val backStack = rememberNavBackStack(backStackConfiguration, root)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fold = rememberVerticalFold()
        val panes = remember(maxWidth, fold) { panes(maxWidth, fold) }
        val besideList by rememberUpdatedState(panes != null)
        val requested by requests.message.collectAsStateWithLifecycle()
        LaunchedEffect(requested, root) {
            val id = requested ?: return@LaunchedEffect
            if (root != AppKey.Home) return@LaunchedEffect
            backStack.openRequestedMessage(id, besideList)
            requests.opened()
        }
        val strategy = remember(panes) { ListDetailStrategy<NavKey>(panes) }
        val density = LocalDensity.current
        val autofill = LocalAutofillManager.current
        NavDisplay(
            backStack = backStack,
            onBack = { backStack.back(autofill) },
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
            sceneStrategies = listOf(strategy, SinglePaneSceneStrategy()),
            transitionSpec = { density.openScreen() },
            popTransitionSpec = { density.closeScreen() },
            // The back gesture scrubs the same motion as Back.
            predictivePopTransitionSpec = { density.closeScreen() },
            entryProvider = entryProvider {
                entry<AppKey.SignIn> { Opaque { SignInRoute(onCreateAccount = { backStack.add(AppKey.SignUp) }) } }
                entry<AppKey.SignUp> { Opaque { SignUpRoute(onSignIn = { backStack.pop() }) } }
                entry<AppKey.RecoveryKey> { Opaque { RecoveryKeyRoute() } }
                entry<AppKey.Home>(metadata = listPane { Opaque { NoMessageOpen() } }) {
                    Opaque {
                        InboxRoute(
                            onSettings = { backStack.add(AppKey.Settings) },
                            onTopics = { add -> backStack.add(AppKey.Topics(add)) },
                            onOpen = { backStack.openMessage(it, besideList) },
                            onChanges = { backStack.add(AppKey.Changes) },
                            onDevices = { backStack.add(AppKey.Devices) },
                            selected = if (besideList) (backStack.lastOrNull() as? AppKey.Message)?.id else null,
                        )
                    }
                }
                entry<AppKey.Message>(metadata = detailPane) { key ->
                    val below = remember(key) { Below(key) }.of(backStack)
                    Opaque { MessageRoute(key.id, onBack = { backStack.pop() }, besideList = besideList && below == AppKey.Home) }
                }
                settingsEntries(backStack)
                topicEntries(backStack) { besideList }
            },
        )
    }
}

/** Settings and what opens from it: the account's devices, What's new, About and its licences, and deleting the account. */
private fun EntryProviderScope<NavKey>.settingsEntries(backStack: NavBackStack<NavKey>) {
    entry<AppKey.Settings> {
        Opaque {
            SettingsRoute(
                onBack = { backStack.pop() },
                onAbout = { backStack.add(AppKey.About) },
                onChanges = { backStack.add(AppKey.Changes) },
                onDeleteAccount = { backStack.add(AppKey.DeleteAccount) },
                onDevices = { backStack.add(AppKey.Devices) },
            )
        }
    }
    entry<AppKey.Devices> { Opaque { DevicesRoute(onBack = { backStack.pop() }) } }
    entry<AppKey.Changes> { Opaque { ChangesRoute(onBack = { backStack.pop() }) } }
    entry<AppKey.About> { Opaque { AboutRoute(onBack = { backStack.pop() }, onLibrary = { backStack.add(AppKey.Licence(it)) }) } }
    entry<AppKey.Licence> { key -> Opaque { LicenceRoute(key.id, onBack = { backStack.pop() }) } }
    entry<AppKey.DeleteAccount> { Opaque { DeleteAccountRoute(onBack = { backStack.pop() }) } }
}

/** Topics and a topic, which share the screen on a wide window as the inbox and a message do. */
private fun EntryProviderScope<NavKey>.topicEntries(backStack: NavBackStack<NavKey>, besideList: () -> Boolean) {
    entry<AppKey.Topics>(metadata = listPane { Opaque { NoTopicOpen() } }) { key ->
        Opaque {
            TopicsRoute(
                onBack = { backStack.pop() },
                onOpen = { backStack.openTopic(it, besideList()) },
                startAdding = key.add,
                selected = if (besideList()) (backStack.lastOrNull() as? AppKey.Topic)?.id else null,
                // A new topic opens beside the list at once; on a phone the list stays, the new row in it.
                onOpenNew = { if (besideList()) backStack.openTopic(it, besideList = true) },
            )
        }
    }
    entry<AppKey.Topic>(metadata = detailPane) { key ->
        val below = remember(key) { Below(key) }.of(backStack)
        Opaque { TopicRoute(key.id, onBack = { backStack.pop() }, besideList = besideList() && below is AppKey.Topics) }
    }
}

/** A screen on the canvas colour, so the one under it doesn't show through while they slide; its cursor hides while it moves. */
@Composable
private fun Opaque(content: @Composable () -> Unit) {
    // Not isRunning, which turns true only a frame after the slide starts: that frame showed both cursors.
    val moving = LocalNavAnimatedContentScope.current.transition.let { it.currentState != it.targetState }
    Box(Modifier.fillMaxSize().background(WhspTheme.colors.bgCanvas)) {
        CompositionLocalProvider(LocalCursorStill provides moving) { content() }
    }
}

/** The system's Back: it never signs anyone in, so [autofill] is cancelled first, or Android offers to save what was typed once the fields leave. */
private fun NavBackStack<NavKey>.back(autofill: AutofillManager?) {
    autofill?.cancel()
    removeLastOrNull()
}

private fun NavBackStack<NavKey>.pop() {
    if (size > 1) removeAt(lastIndex)
}
