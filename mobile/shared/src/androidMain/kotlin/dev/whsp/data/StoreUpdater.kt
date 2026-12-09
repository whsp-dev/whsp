package dev.whsp.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog

/**
 * Google Play's listing, however this copy was installed: the APK on GitHub releases is Play's own, so Play updates it too.
 */
class StoreUpdater(private val context: Context) : Updater {
    override val source: UpdateSource = UpdateSource.GooglePlay

    // The Play app's listing; a phone without it opens the web's.
    override fun open() {
        view(PLAY_APP) || view(PLAY_PAGE)
    }

    private fun view(uri: String): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        log.i(e) { "nothing on this phone opens the update's page" }
        false
    }

    private companion object {
        val log = WhspLog.logger(LogTag.UI)

        /** The release's id on Play: a debug build's own id has no listing. */
        const val PLAY_APP = "market://details?id=dev.whsp.app"
        const val PLAY_PAGE = "https://play.google.com/store/apps/details?id=dev.whsp.app"
    }
}
