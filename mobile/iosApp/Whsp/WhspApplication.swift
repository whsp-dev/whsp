import SwiftUI
import WhspShared

/// The iPhone app: the shared Kotlin code's one screen, with the graph started from what the build put in the Info.plist.
@main
struct WhspApplication: App {
    init() {
        let info = Bundle.main.infoDictionary ?? [:]
        guard let server = info["WhspServer"] as? String,
            let version = info["CFBundleShortVersionString"] as? String,
            let buildId = info["WhspBuildId"] as? String
        else {
            fatalError("Info.plist lacks WhspServer, CFBundleShortVersionString or WhspBuildId")
        }
        #if DEBUG
            let debug = true
        #else
            let debug = false
        #endif
        EntryKt.startWhsp(server: server, version: version, buildId: buildId, debug: debug)
    }

    var body: some Scene {
        WindowGroup {
            ComposeScreen().ignoresSafeArea()
        }
    }
}

/// The Compose screen in SwiftUI; Compose draws under the bars and keeps clear of them itself.
private struct ComposeScreen: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        EntryKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
