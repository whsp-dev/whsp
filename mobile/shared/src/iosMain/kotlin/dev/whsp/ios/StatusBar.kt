package dev.whsp.ios

import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIStatusBarStyle
import platform.UIKit.UIStatusBarStyleDarkContent
import platform.UIKit.UIStatusBarStyleDefault
import platform.UIKit.UIStatusBarStyleLightContent
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIViewController
import platform.UIKit.addChildViewController
import platform.UIKit.didMoveToParentViewController

/**
 * The status bar's style for the theme the app shows, which can differ from the system's (Settings, Theme): SystemBars sets [dark]
 * and asks the window's root, a [StatusBarHost], to read it again. Until it first does, the system's style.
 */
internal object StatusBar {
    var dark: Boolean? = null

    val style: UIStatusBarStyle
        get() =
            when (dark) {
                true -> UIStatusBarStyleLightContent
                false -> UIStatusBarStyleDarkContent
                null -> UIStatusBarStyleDefault
            }
}

/**
 * Holds [content] (the Compose screen) filling it, and gives the system [StatusBar]'s style: Compose's own controller takes the
 * style from its parent, so this is the parent the app makes its window's root.
 */
@OptIn(ExperimentalForeignApi::class)
internal class StatusBarHost(private val content: UIViewController) : UIViewController(nibName = null, bundle = null) {
    override fun viewDidLoad() {
        super.viewDidLoad()
        addChildViewController(content)
        content.view.setFrame(view.bounds)
        content.view.autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
        view.addSubview(content.view)
        content.didMoveToParentViewController(this)
    }

    override fun preferredStatusBarStyle(): UIStatusBarStyle = StatusBar.style
}
