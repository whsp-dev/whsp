package dev.whsp.data

/** Where this copy of the app is updated from (design/force-update.md): the Update screen's one button says which. */
enum class UpdateSource {
    /** Google Play's listing, for the app under its own id (`dev.whsp.app`), however it was installed. */
    GooglePlay,

    /** The App Store's page, for the app under its own id (`dev.whsp.app`). */
    AppStore,

    /** A build under another id (a fork, a build of one's own): whsp.dev/update, since no store lists it. */
    Download,
}

/** Opens the place this app is updated from. Never Play's in-app update API: the GitHub APK must run without Play services. */
interface Updater {
    val source: UpdateSource

    /** Opens [source]'s page for whsp. */
    fun open()
}

/** The page every platform's ways to update are on, for a build no store lists. */
const val UPDATE_PAGE = "https://whsp.dev/update"
