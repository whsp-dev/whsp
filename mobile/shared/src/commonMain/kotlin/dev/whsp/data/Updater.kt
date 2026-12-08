package dev.whsp.data

/** Where this copy of the app is updated from (design/force-update.md): the Update screen's one button says which. */
enum class UpdateSource {
    /** Installed by Google Play: its listing. */
    GooglePlay,

    /** The App Store: its page. */
    AppStore,

    /** Installed some other way (the APK from GitHub releases): whsp.dev/update, which says how. */
    Download,
}

/** Opens the place this app is updated from. Never Play's in-app update API: the APK from GitHub must update without Play. */
interface Updater {
    val source: UpdateSource

    /** Opens [source]'s page for whsp. */
    fun open()
}

/** The page every platform's ways to update are on, for a copy not installed by a store. */
const val UPDATE_PAGE = "https://whsp.dev/update"
