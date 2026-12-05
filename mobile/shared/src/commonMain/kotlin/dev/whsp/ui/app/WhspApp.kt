package dev.whsp.ui.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import dev.whsp.data.Session
import dev.whsp.ui.components.platform.rememberWebUriHandler
import dev.whsp.ui.home.HomeRoute
import dev.whsp.ui.recovery.RecoveryKeyRoute
import dev.whsp.ui.signin.SignInRoute
import dev.whsp.ui.signup.SignUpRoute
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import org.koin.compose.koinInject

private val backStackConfiguration = SavedStateConfiguration { serializersModule = appKeys }

/**
 * The app, in the paper-light theme whatever the system says (docs/MOBILE.md: light only in v1). The [Session] picks the [Gate];
 * each gate has its own back stack of [AppKey]s, starting at its first screen, and the app fades from one to the next (signed in,
 * locked, the recovery key saved). Within one, screens move as Android's own do. Links to the web open in a Custom Tab.
 */
@Composable
fun WhspApp(modifier: Modifier = Modifier, session: Session = koinInject()) {
    WhspTheme(ThemeChoice.Light) {
        CompositionLocalProvider(LocalUriHandler provides rememberWebUriHandler()) {
            val state by session.state.collectAsStateWithLifecycle()
            AnimatedContent(
                targetState = state.gate(),
                modifier = modifier.fillMaxSize().background(WhspTheme.colors.bgCanvas),
                transitionSpec = { switchPart() },
            ) { gate ->
                val root = gate.root
                if (root == null) Box(Modifier.fillMaxSize()) else GateScreens(root)
            }
        }
    }
}

/** One gate's screens: a back stack from [root], each entry with its own saved state and ViewModels. */
@Composable
private fun GateScreens(root: AppKey) {
    val backStack = rememberNavBackStack(backStackConfiguration, root)
    val density = LocalDensity.current
    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
        transitionSpec = { density.openScreen() },
        popTransitionSpec = { density.closeScreen() },
        // The back gesture scrubs the same motion as Back.
        predictivePopTransitionSpec = { density.closeScreen() },
        entryProvider = entryProvider {
            entry<AppKey.SignIn> { Opaque { SignInRoute(onCreateAccount = { backStack.add(AppKey.SignUp) }) } }
            entry<AppKey.SignUp> { Opaque { SignUpRoute(onSignIn = { backStack.pop() }) } }
            entry<AppKey.RecoveryKey> { Opaque { RecoveryKeyRoute() } }
            entry<AppKey.Home> { Opaque { HomeRoute() } }
        },
    )
}

/** A screen on the canvas colour, so the one under it doesn't show through while they slide. */
@Composable
private fun Opaque(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(WhspTheme.colors.bgCanvas)) { content() }
}

private fun NavBackStack<NavKey>.pop() {
    if (size > 1) removeAt(lastIndex)
}
