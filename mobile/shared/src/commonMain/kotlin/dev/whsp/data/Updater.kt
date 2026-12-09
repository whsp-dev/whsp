package dev.whsp.data

/** Where this copy of the app is updated from (design/force-update.md): the Update screen's one button says which. */
enum class UpdateSource {
    /** Google Play: its listing. */
    GooglePlay,

    /** The App Store: its page. */
    AppStore,
}

/** Opens the place this app is updated from. Never Play's in-app update API: the GitHub APK must run without Play services. */
interface Updater {
    val source: UpdateSource

    /** Opens [source]'s page for whsp. */
    fun open()
}
