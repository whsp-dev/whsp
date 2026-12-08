import SwiftUI
import WhspShared

/// The iPhone app: the shared Kotlin code's one screen, with the graph started from what the build put in the Info.plist.
@main
struct WhspApplication: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate

    init() {
        let info = Bundle.main.infoDictionary ?? [:]
        guard let server = info["WhspServer"] as? String,
            let ownVersion = info["CFBundleShortVersionString"] as? String,
            let buildId = info["WhspBuildId"] as? String
        else {
            fatalError("Info.plist lacks WhspServer, CFBundleShortVersionString or WhspBuildId")
        }
        // A Debug build may claim an older version (WHSP_DEBUG_CLAIMED_VERSION, Config/Base.xcconfig); a Release build never does.
        let claimed = info["WhspClaimedVersion"] as? String ?? ""
        let version = claimed.isEmpty ? ownVersion : claimed
        #if DEBUG
            let debug = true
        #else
            let debug = false
        #endif
        // Which of Apple's push services this build's device token belongs to (Config/Base.xcconfig).
        let apnsEnvironment = info["WhspApnsEnvironment"] as? String
        EntryKt.startWhsp(server: server, version: version, buildId: buildId, apnsEnvironment: apnsEnvironment, debug: debug)
    }

    var body: some Scene {
        WindowGroup {
            ComposeScreen().ignoresSafeArea()
        }
    }
}

/// What only an app delegate is told: how registering for remote notifications went. The shared code asks for it (when an
/// account is open) and gets the device token, or the failure, here.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        EntryKt.pushTokenReceived(token: deviceToken)
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: any Error) {
        // The error's domain and code say why (no aps-environment entitlement, no connection); its text is for a person.
        let error = error as NSError
        EntryKt.pushRegistrationFailed(reason: "\(error.domain) \(error.code)")
    }
}

/// The Compose screen in SwiftUI; Compose draws under the bars and keeps clear of them itself.
private struct ComposeScreen: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        EntryKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
