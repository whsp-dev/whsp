package dev.whsp.ui.components.platform

/** What the human check page told the app ([HumanCheckFrame]). */
sealed interface HumanCheckEvent {
    /** The check passed: [token] goes with the sign-up, once. */
    data class Passed(val token: String) : HumanCheckEvent

    /** A pass that wasn't used in time expired: the page shows the check again. */
    data object Expired : HumanCheckEvent

    /** The check couldn't load or run (no connection, a WebView too old for the message listener). */
    data object Failed : HumanCheckEvent
}
