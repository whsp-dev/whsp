package dev.whsp.data

import platform.Foundation.NSURL
import platform.UIKit.UIApplication

/** The App Store's page for whsp: the only way an iPhone app is updated. */
class AppStoreUpdater : Updater {
    override val source: UpdateSource = UpdateSource.AppStore

    override fun open() {
        val url = NSURL.URLWithString(APP_STORE_PAGE) ?: return
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = null)
    }

    private companion object {
        const val APP_STORE_PAGE = "itms-apps://apps.apple.com/app/id6843646378"
    }
}
