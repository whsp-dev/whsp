package dev.whsp.data

import platform.Foundation.NSBundle
import platform.Foundation.NSURL
import platform.UIKit.UIApplication

/** The App Store's page for whsp, for the app under its own bundle id; any other build (a fork's) gets whsp.dev/update. */
class AppStoreUpdater : Updater {
    override val source: UpdateSource =
        if (NSBundle.mainBundle.bundleIdentifier == APP_ID) UpdateSource.AppStore else UpdateSource.Download

    override fun open() {
        val url = NSURL.URLWithString(if (source == UpdateSource.AppStore) APP_STORE_PAGE else UPDATE_PAGE) ?: return
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = null)
    }

    private companion object {
        const val APP_ID = "dev.whsp.app"
        const val APP_STORE_PAGE = "itms-apps://apps.apple.com/app/id6843646378"
    }
}
