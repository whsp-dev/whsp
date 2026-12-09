package dev.whsp.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog

/**
 * Google Play's listing for the app under its own id, however it was installed (the APK on GitHub releases is Play's own, so
 * Play updates it too); any other build (a fork's) gets whsp.dev/update ([UPDATE_PAGE]).
 */
class StoreUpdater(private val context: Context) : Updater {
    override val source: UpdateSource =
        if (context.packageName == APP_ID) UpdateSource.GooglePlay else UpdateSource.Download

    override fun open() {
        when (source) {
            // The Play app's listing; a phone without it opens the web's.
            UpdateSource.GooglePlay -> view(PLAY_APP) || view(PLAY_PAGE)
            else -> view(UPDATE_PAGE)
        }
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
        const val APP_ID = "dev.whsp.app"
        const val PLAY_APP = "market://details?id=$APP_ID"
        const val PLAY_PAGE = "https://play.google.com/store/apps/details?id=$APP_ID"
    }
}
