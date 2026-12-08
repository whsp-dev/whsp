package dev.whsp.ui.app

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

/**
 * Where the app can be: each screen is a key on a back stack (Navigation 3), saved with the activity's state, so the stack survives
 * the process being stopped. A key carries only ids, never a secret or a message's text. Each [Gate]
 * has its own stack, starting at its first screen.
 */
@Serializable
sealed interface AppKey : NavKey {
    /** Sign-in, or unlock with the remembered email. */
    @Serializable
    data object SignIn : AppKey

    @Serializable
    data object SignUp : AppKey

    /** The recovery key, shown once after sign-up. */
    @Serializable
    data object RecoveryKey : AppKey

    /** The signed-in app's first screen. */
    @Serializable
    data object Home : AppKey

    /** One message on its own, by its id. */
    @Serializable
    data class Message(val id: String) : AppKey

    @Serializable
    data object Settings : AppKey

    @Serializable
    data object About : AppKey

    /** What's new: the app's change log. */
    @Serializable
    data object Changes : AppKey

    /** A licence opened from About: a third-party library's by the library's id, or whsp's own ([dev.whsp.data.OWN_LICENCE]). */
    @Serializable
    data class Licence(val id: String) : AppKey

    @Serializable
    data object DeleteAccount : AppKey

    /** The account's devices getting notifications. */
    @Serializable
    data object Devices : AppKey

    /** The account's topics; [add] opens the Add sheet as it first shows (the inbox's Add topic). */
    @Serializable
    data class Topics(val add: Boolean = false) : AppKey

    /** One topic, by its id: never its keys. */
    @Serializable
    data class Topic(val id: String) : AppKey
}

/** How the back stack is saved: every [AppKey], listed for platforms that can't find subclasses by reflection. */
internal val appKeys = SerializersModule {
    polymorphic(NavKey::class) {
        subclass(AppKey.SignIn::class)
        subclass(AppKey.SignUp::class)
        subclass(AppKey.RecoveryKey::class)
        subclass(AppKey.Home::class)
        subclass(AppKey.Message::class)
        subclass(AppKey.Settings::class)
        subclass(AppKey.About::class)
        subclass(AppKey.Licence::class)
        subclass(AppKey.DeleteAccount::class)
        subclass(AppKey.Devices::class)
        subclass(AppKey.Topics::class)
        subclass(AppKey.Topic::class)
    }
}
