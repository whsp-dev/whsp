package dev.whsp.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog

/**
 * Google Play's listing for a copy Play installed, else whsp.dev/update ([UPDATE_PAGE]): the APK from GitHub releases, or one
 * a person installed by hand. Which installer it was comes from the system (`getInstallSourceInfo`), asked once.
 */
class StoreUpdater(private val context: Context) : Updater {
    override val source: UpdateSource by lazy { if (installer() == PLAY) UpdateSource.GooglePlay else UpdateSource.Download }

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

    private fun installer(): String? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            // The only way to ask before Android 11.
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(context.packageName)
        }
    } catch (
        // The package manager can't say (the package isn't found, which can't be for this app): not Play, so the web page.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        log.w(e) { "the installer couldn't be read" }
        null
    }

    private companion object {
        val log = WhspLog.logger(LogTag.UI)
        const val PLAY = "com.android.vending"

        /** The release's id on Play: a debug build's own id has no listing. */
        const val PLAY_APP = "market://details?id=dev.whsp.app"
        const val PLAY_PAGE = "https://play.google.com/store/apps/details?id=dev.whsp.app"
    }
}
