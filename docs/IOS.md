# The iPhone app: research

What would it take to ship whsp's app on iOS? Less than a new app, more than a build target. The shared code already compiles for
iOS, and most of the app (screens, sync, cache, crypto, the API client) is common Kotlin that runs there unchanged. What is missing
is everything around it: an Xcode project to host it, the Keychain behind `SecretStore`, the human check's web view, notifications,
and above all **push**, which on iOS cannot work the way the Android app's data-only FCM wake-up does. Push is the one part that
changes the server and the protocol, and the one part with real risk.

This is research written in December 2026. Phases I1 to I4 (§4) are built: the app runs on the simulator and signs for a phone,
signs up past the human check, and has push on the server and in the app, which a phone has yet to check. Of I5, the release,
what the repository can hold is built, and the rest is the owner's (§4). It follows `docs/MOBILE.md` (decision 7) and the
`PLAN.md` items it would close: **M1** (an iOS Notification Service Extension linking `core`) and the iOS half of **M2** (push
carrying only ciphertext).

## 1. Today's state

Phases I1 and I2 (§4) are done: the app builds for the simulator and, signed, for a phone, and on a simulator it signs up (past
the human check, with Turnstile's test keys), signs in, keeps the live inbox over the account socket, and runs Settings, About,
Lock and Delete account against a local `whsp-server`. The app's half of push (I4) is built too: it registers with APNs and the
server, and its Notification Service Extension opens each push on the phone (§2.4, As built). The server's half (I3) is built
as well: `whsp-server` sends through APNs. No push has reached the app from a server yet: that needs a signed build on a phone
(§4, I4). For the release (I5) the project carries whsp's version, the privacy manifests, a Release check and the upload lanes
(The Xcode project, below); the declarations and the App Store Connect record are the owner's (§4, I5).

### What declares iOS

| Module | iOS targets | iOS source sets | Notes |
| :--- | :--- | :--- | :--- |
| `core` | `iosArm64`, `iosSimulatorArm64` | none (all common) | cryptography-kotlin's `provider-optimal`. `:core:iosSimulatorArm64Test` runs the test vectors on a simulator, in `scripts/check.sh` |
| `client` | `iosArm64`, `iosSimulatorArm64` | `appleMain` (shared with macOS) | `Platform.apple.kt`: Ktor's Darwin engine and its error text. Its tests are `nativeTest` and need `:server`, which has no iOS target, so they run on macOS only |
| `mobile/shared` | `iosArm64`, `iosSimulatorArm64` | `iosMain` | Exported as the static framework `WhspShared`; `dev.whsp.ios` holds what Swift calls (`startWhsp`, `MainViewController`) |
| `mobile/push` | `iosArm64`, `iosSimulatorArm64` | `commonMain`, `iosMain` | What the Notification Service Extension runs, on `core` and `client` alone: exported as the static framework `WhspPush`, and part of `WhspShared` too, so the app and the extension share the Keychain code. `:mobile:push:iosSimulatorArm64Test` runs its tests |
| `mobile/iosApp` | | | The host app: an XcodeGen project (§1, The Xcode project) with a SwiftUI `App`, the extension and an XCTest target |
| `server`, `cli` | none | | not wanted on iOS |

`mobile/` is in the build only where an Android SDK is found (`settings.gradle.kts`), so the iOS side of `mobile/shared` needs one
too. That stays: `mobile/shared` applies the Android multiplatform library plugin, which can't be configured without an SDK, and
taking it out where none is found would mean a second build script for one module. An iOS-only build machine would need that
split; this project's Mac has both.

### What `iosMain` holds

| `expect` / interface | iOS | Real? |
| :--- | :--- | :--- |
| `platformModule` (Koin) | binds `KeychainSecretStore`, `UserDefaultsPreferences`, `NativeSqliteDriver` | yes |
| `SecretStore` | `KeychainSecretStore`: one generic-password item (§2.2), tested by `mobile/iosApp/WhspTests` in the app | yes |
| `Preferences` | `UserDefaultsPreferences`, all eight fields | yes |
| SQLDelight driver | `NativeSqliteDriver(CacheDb.Schema, "whsp-cache.db")` | yes, in the app's own container (§2.3) |
| `decompose` (search) | `NSString.decomposedStringWithCanonicalMapping` | yes |
| `localDay`, `formatTime`, `formatDay`, `formatDateTime` | `NSDateFormatter` | yes |
| `plainTextClip` | `ClipEntry.withPlainText` | yes |
| `rememberReducedMotion` | `UIAccessibilityIsReduceMotionEnabled()`, and follows the change notification while open | yes |
| `HumanCheckFrame`, `PrepareHumanCheck` | `WKWebView` in a `UIKitView` with the bridge script and an origin-checked handler (§2.6); nothing to prepare | yes |
| `rememberNotificationSettings` | `UNUserNotificationCenter`'s settings, read again on each resume; `open()` opens the app's notification settings. iOS asks only once, so after a refusal the inbox's card opens them | yes |
| `rememberWebUriHandler` | `SFSafariViewController` for http and https, else Compose's handler | yes |
| `SystemBars` | the hosting view controller's `preferredStatusBarStyle` follows the app's theme (`StatusBarHost` in `dev.whsp.ios`) | yes |
| `LicenceSource` | `files/aboutlibraries.json` in compose resources, written on each build by the AboutLibraries plugin from `iosMain`'s libraries | yes |
| `AppConfig` | server, version and build id from `Info.plist`, which the xcconfigs and a build phase fill (§1, The Xcode project) | yes |

Push has its own Koin module, `pushModule` in `iosMain` (Android's is in `androidApp`), which `startWhsp` adds:

| Interface | iOS | Notes |
| :--- | :--- | :--- |
| `PushService` | `ApnsPushService` | `register()` asks UIKit for the device token and waits for the app delegate (Swift, `WhspApplication.swift`) to hand it over through `pushTokenReceived`; a token that arrives later goes to `PushRegistrar.addressSeen`. Also gives the registration its `push_keys` (`PushKeyStore`) and `apns_environment` |
| `Notifier` | `IosNotifier` | For what `PushWake` finds by syncing: a local notification per message, unless one with that message id already shows (the extension's); `cancel` takes down by the message id in `userInfo` |
| a notification's tap | `NotificationDelegate` and `NotificationTaps` | The `UNUserNotificationCenterDelegate`, set in `startWhsp` so a tap that starts the app is caught: it syncs, then opens the message through `OpenRequests`. In the foreground a push is presented as in the background (`willPresent` gives banner, list and sound), unless an inbox list on screen shows the message by its filters and search (`seenArriving`: the message opened from the cache, or after a sync), as on Android; locked, it's presented. The app itself never posts what the socket brings: the extension has shown it |

About lists the iOS app's own libraries (103 today), which differ from Android's: no Firebase or AndroidX-only artefacts, Ktor's
Darwin engine instead of OkHttp. Android's list is unchanged (its app module's plugin, into `res/raw`). Some names appear twice
(JetBrains' and Google's AndroidX artefacts share names, as do Koin's and Kermit's modules), as they do on Android.

### The Xcode project

`mobile/iosApp/project.yml` is the project, for [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`).
`Whsp.xcodeproj` is generated by `scripts/ios.sh` before each build and git-ignored, so the YAML is the only place the project
changes and merges stay readable.

- **Targets.** `Whsp` (the app, bundle id `dev.whsp.app`, iPhone, iOS 17, product name `whsp`), `WhspNotifications` (the
  Notification Service Extension, `dev.whsp.app.notifications`, embedded in the app) and `WhspTests` (unit tests hosted in the
  app: the Keychain needs a host app, and Kotlin/Native's iOS test binary gets `errSecNotAvailable` from it).
- **The Kotlin frameworks** come from a build phase before Compile Sources in each target, `scripts/ios-framework.sh` with the
  module (`:mobile:shared` for the app, `:mobile:push` for the extension), which runs that module's
  `embedAndSignAppleFrameworkForXcode`; it finds a JDK (`/usr/libexec/java_home`, else Android Studio's) and the Android SDK
  (`ANDROID_HOME`, else `~/Library/Android/sdk`), since Gradle needs both. The extension is built first, so the two Gradle runs
  never overlap. The first build takes minutes; later ones reuse Gradle's cache.
- **Settings** come from `Config/{Base,Debug,Release}.xcconfig`. Release talks to `https://whsp.dev`; Debug to
  `WHSP_DEBUG_SERVER`, the same by default, set in `Local.xcconfig` or on the command line
  (`WHSP_DEBUG_SERVER=http://localhost:8080 scripts/ios.sh run`). A build phase after the build stamps the git commit into
  `Info.plist` (`WhspBuildId`, shown in About) and, in Debug only, adds `NSAllowsLocalNetworking` and the local network prompt's
  text, so only a debug build reaches plain `http://` on this machine or the network.
- **The version** is whsp's one version (`docs/MOBILE.md`, R-A3): `scripts/ios.sh generate` copies `whsp.version` from
  `gradle.properties` into `Config/Version.xcconfig` (git-ignored) as `MARKETING_VERSION`, which `Base.xcconfig` includes for the
  app and the extension alike. A build from Xcode gets it too, and the app's build stops, saying to run `generate`, when the
  project was generated before the version changed. About shows it (`CFBundleShortVersionString`) beside the build ID, the git
  commit, as on Android. **The build number** (`CURRENT_PROJECT_VERSION`, `CFBundleVersion`) is 1 in `Base.xcconfig` and is
  given on xcodebuild's command line for an upload (`WHSP_BUILD_NUMBER`, below), so the app and the extension always carry the
  same one, as Apple requires. Neither is in `project.yml`: a project setting would win over the xcconfig.
- **iPhone and iPad.** `TARGETED_DEVICE_FAMILY` is `1,2` on each target. An app for iPads must take all four orientations
  there (`UISupportedInterfaceOrientations~ipad` in the app's Info.plist; an iPhone keeps its three) and show iPad
  screenshots. On an iPad's wide window the shared screens put the inbox and a message side by side.
- **Privacy manifests.** `Whsp/PrivacyInfo.xcprivacy` and `WhspNotifications/PrivacyInfo.xcprivacy`, each copied into its
  bundle (§2.8 has what they declare and why).
- **Signing.** Automatic (`CODE_SIGN_STYLE: Automatic`) with the team from `mobile/iosApp/Local.xcconfig`, which is git-ignored:
  copy `Local.xcconfig.example` and set `DEVELOPMENT_TEAM` to the team's 10-character id (the Apple Developer account's
  Membership page, or Xcode's Settings, Accounts). Xcode then makes and renews the development certificate and profile itself
  (`-allowProvisioningUpdates`); the phone must be registered to the team, which Xcode does when it's attached. Simulator builds
  and the checks need no team.
- **Capabilities** are each target's entitlements file: `Whsp/Whsp.entitlements` (push's `aps-environment` and the App Group
  `group.dev.whsp.app`) and `WhspNotifications/WhspNotifications.entitlements` (the App Group). Both App IDs are registered with
  them (§4, I0), so automatic signing finds or makes the profiles. `aps-environment` is `$(WHSP_APNS_ENVIRONMENT)`, which
  `Config/Debug.xcconfig` sets to `development` and `Release.xcconfig` to `production`; the same setting fills `Info.plist`'s
  `WhspApnsEnvironment`, which the app registers as its `apns_environment`, so the two can't disagree. Xcode rewrites the
  entitlement to `production` when it exports for TestFlight or the App Store; a Release build signed for development would
  need `WHSP_APNS_ENVIRONMENT = development` in `Local.xcconfig`. Time Sensitive Notifications is not among them yet (§2.4, As
  built). A simulator build signed the default way ("Sign to Run Locally", what `scripts/ios.sh build`, `run` and `test`
  make) carries the entitlements, so the shared Keychain group works there with no team. An unsigned one has none and stops
  at the Keychain on launch, so only `release`, which is checked and never run, builds unsigned.
- **The icon** is `design/logo/whsp-icon.svg` (the mark on the dark canvas, as Android's adaptive icon), drawn to the one 1024 px
  PNG iOS needs by `scripts/ios-icon.mjs`; run it again after changing the SVG. **The launch screen** is the canvas colour of the
  system's theme (`Canvas` in the asset catalog), the twin of Android's window background, so the first frame doesn't flash white
  before Compose draws.
- **`scripts/ios.sh`** `generate`, `build` (for the simulator, signed to run locally: what the checks run), `release` (the Release
  configuration, unsigned, for the simulator, then the release check below; no team), `test` (the XCTests on a simulator, signed
  to run locally), `device` (a signed Debug build for a phone), `run` (build, install and launch on a simulator) and `archive`
  (below). Products go to `build/ios`.
- **The release check** reads a built Release app and its extension and stops on anything App Store Connect would refuse or a
  release must not carry: both versions are `whsp.version`, the two build numbers are equal, the bundle ids are `dev.whsp.app`
  and `dev.whsp.app.notifications`, the extension's minimum iOS is the app's, both are for iPhones and iPads, the server is
  `https://whsp.dev`, the app reports `production` for APNs, neither has `NSAppTransportSecurity` or
  `NSLocalNetworkUsageDescription`, and each has a privacy manifest that parses.
- **The App Store archive.** `WHSP_BUILD_NUMBER=<n> scripts/ios.sh archive` makes the signed Release archive
  (`build/ios/whsp.xcarchive`), runs the release check on it, and exports the `.ipa` for App Store Connect
  (`build/ios/export/whsp.ipa`, by `ExportOptions.plist`: automatic signing for distribution). It needs the team in
  `Local.xcconfig` and Xcode signed in to an account of that team that may make a distribution certificate (Settings, Accounts);
  it uploads nothing. Never run yet: no team is set on the machine it was written on.
- **Uploads (I5)** go through fastlane (`fastlane/Fastfile`, beside Android's lanes; `bundle install` once, then with a UTF-8
  locale, `LC_ALL=en_GB.UTF-8`). `bundle exec fastlane ios appstore_archive` only builds: the archive and `.ipa` above, build
  number 1 unless `build_number:<n>` is given. `bundle exec fastlane ios appstore_testflight` asks App Store Connect for the
  highest build number the app has, builds with the next, uploads the `.ipa`, waits until it is processed and gives it the
  export compliance answer the previous build had: it is then on TestFlight for the internal group **Team** (App Store
  Connect users only, every build, no beta review; made 2026-12-08; its testers are added in App Store Connect), through the TestFlight
  app. `bundle exec fastlane ios appstore_release` is the release, TestFlight first: the same upload to the Team group, then
  that build, with each language's `release_notes.txt`, sent as version `whsp.version` for review, released as soon as Apple
  approves it. The phones have it while Apple reviews it. `bundle exec fastlane ios appstore_submit` sends a build TestFlight
  already has for review instead, the newest of `whsp.version` unless `build_number:<n>` is given: the build that was tested
  is the one that ships. Both stop while a version is in review or waiting to be released: deliver would rename that one
  instead of making a new version. The lanes take an App Store Connect API key from the environment (`ASC_KEY_ID`, `ASC_ISSUER_ID`,
  `ASC_KEY_FILEPATH`). The team already has one such key for its other apps, and it is reused as it is: the `.p8` file stays
  where the owner keeps it, outside this repository, and nothing here copies it. The key is for the build number and the
  upload; signing is Xcode's own. `bundle exec fastlane ios appstore_screenshots` replaces the listing's screenshots with
  the framed renders in `mobile/store/framed/appstore/<locale>` (`phone`, `tablet` and `duo`; every language rendered, or `locale:<code>`), for the version
  in `gradle.properties`, then runs `appstore_headers`: each language's product page header and search results image (the
  `search-header-*.png` renders), placed through the API's asset library, which fastlane has no action for (`fastlane/asset_library.rb`).
  It touches nothing else, and Apple takes neither while the version is in review. `bundle exec fastlane ios appstore_listing` uploads the listing's texts
  from `mobile/store/metadata/ios/<locale>/` (local, never committed); the build and review stay in App Store Connect. Both
  listing lanes first ran for 1.1.0 (2026-12-07).

### What builds and runs

With Xcode 27.2, Kotlin 2.4.21 and an iPhone 17 simulator on iOS 27.2:

| Step | Result |
| :--- | :--- |
| `:core:iosSimulatorArm64Test` (`IosTestVectorsTest`: the committed vectors with Apple's providers, and the common tests) | pass, 14 tests |
| `:mobile:shared:compileKotlinIosArm64`, `:mobile:shared:linkDebugFrameworkIosSimulatorArm64` | pass |
| `scripts/ios.sh build` (signed to run locally, ad hoc with no team, generic simulator), and its product launched past the Keychain | pass |
| `:mobile:push:iosSimulatorArm64Test` (what the extension makes of a push, and the kept records' formats) | pass, 16 tests |
| `scripts/ios.sh test` (`KeychainSecretStoreTests` and `SharedKeychainTests`, nine tests) | pass |
| `scripts/ios.sh device` (signed Debug, automatic signing) | pass |
| Installed and launched on an iPhone 17 Pro, Debug and Release (`xcrun devicectl device install app`) | pass |
| Release builds, simulator and phone (`xcodebuild -configuration Release`) | pass, once Gradle's heap went from 2 to 4 GB (`gradle.properties`): the release framework's link ran out of memory |
| `scripts/ios.sh release` (unsigned Release for the simulator, then the release check), with no `Local.xcconfig` | pass |
| An unsigned Release build for a phone with `CURRENT_PROJECT_VERSION=42` on the command line | pass: 42 in the app and in the extension |
| `bundle exec fastlane lanes` | lists `ios appstore_archive` and `ios appstore_testflight`; neither has run |

The app's link warns that Skiko's ICU data object was built for a newer iOS simulator than the deployment target (17.0); harmless,
and not under our control. Swift sees every public Kotlin class through the framework header (about 25,000 lines); marking what
Swift doesn't need `internal`, or exporting less, would shrink it and speed up Swift's compile, which isn't urgent.

### On a simulator

Checked against a local `whsp-server`, in both themes: sign-up with the recovery key, the notification prompt, the inbox filling
live as `whsp pub` sends, a message's page, Settings (the server, notifications on, the theme switch moving the status bar's colour
with it, including against the system's own choice), About with the licences opening in a Safari view, Lock and unlock, and Delete
account back to sign-in. The swipe from the left edge goes back, as on Android's predictive back. Sign-up past the human check was
checked later (I2), against a server with Turnstile's test keys, in both themes: the widget loads in the frame, passes, and the
account is made.

What looks different from Android: very little, because Compose draws everything itself, and the fonts and spacing match. Long
lists (About's licences) stop at the bottom safe area, so a band of background colour shows under the last row above the home
indicator; worth comparing with Android's edge to edge. The keyboard is iOS's own.

**Push (I4).** A simulator on an Apple silicon Mac gets a real device token (80 bytes on iOS 27.2), and the app registered with
a local server as `ios` with its push keys and `development`. What can't be had there is a push through the extension:
`xcrun simctl push` puts the payload straight into the notification store, so on iOS 27.2 the placeholder shows ("New message",
from the app's `Localizable.strings`: the `loc-key` resolves) and the extension is never started, whatever `mutable-content`
says. So the extension's class was driven once, by a throwaway XCTest in the app's process, with the simulator's real Keychain
items and pushes encrypted for its registered keys: a push with its message gave the topic's name, the text, the topic as thread,
the ids in `userInfo`, and the server's level and sound unchanged; a push without one fetched the newest from the server and
showed the same; with the server stopped, an unknown topic, a body that isn't a payload or a blob that isn't encrypted, the
placeholder came back untouched. A notification carrying the ids, tapped with the app stopped, started it and opened the
message; the same push with the app in front showed nothing (since changed: it's presented unless the inbox list on
screen shows it, not yet checked on a simulator or a phone). The recipe, for the parts a simulator can do:

```sh
WHSP_DEBUG_SERVER=http://localhost:8097 WHSP_SIMULATOR=<udid> scripts/ios.sh run    # sign in, allow notifications
# A push as the server would send it, for keys taken from the server's devices table (p256dh:auth):
WHSP_SAMPLE_PUSH=push.apns WHSP_SAMPLE_PUSH_KEYS=<p256dh>:<auth> \
  WHSP_SAMPLE_PUSH_PAYLOAD='{"message_count":1,"topic_id":"<id>"}' ./gradlew :core:jvmTest --rerun --tests '*SamplePushTest'
xcrun simctl push <udid> dev.whsp.app push.apns                                     # the placeholder, as when nothing opens
```

A payload with `whsp_message_id` and `whsp_topic_id` beside `aps` stands in for what the extension delivers, to try a tap.

**A real push, on a simulator.** A local server started with the team's APNs key (`WHSP_APNS_*`, the topic `dev.whsp.app`)
passed `--check-push` against Apple and pushed to the simulator through Apple's sandbox, and that push does start the
extension, in its own process: it read the shared Keychain items, opened the message and delivered the notification in about
20 ms, with the message's title, the topic as subtitle and the text; tapped, it opened the message. Two things to know when
repeating it. A newly installed app's push topic can be listed as ignored by the simulator, which then drops what Apple
delivers (`Received message for ignored topic` in apsd's log): restarting the simulator cleared it. And one install, built
with `DEVELOPMENT_TEAM` set in `Local.xcconfig`, was never given a device token (no answer in the app's 10 seconds, three
launches); the build without it got one at once. Seen once, cause not established.

**Launch time.** Measured with Instruments' App Launch template on an iPhone 17 Pro, from the process starting to the first
frame: 0.19 s for a Release build (Compose's first frame 0.10 s), 0.57 s for a Debug build (0.41 s), since Debug Kotlin/Native
code is unoptimised. On the simulator both take about half a second. So a slow start is a Debug build's; no splash screen is
needed beyond the canvas-coloured launch screen, which covers the wait without a white flash.

## 2. The gaps, one by one

### 2.1 The host app and the project

- **Export the shared module as a framework.** In `mobile/shared`: `binaries.framework { baseName = "WhspShared"; isStatic = true }`
  for both iOS targets, plus an `iosMain` entry point, `fun MainViewController(): UIViewController = ComposeUIViewController {
  WhspApp() }`, and `fun startWhsp(server: String, version: String, build: String)` that starts Koin with `whspModules(…)` and an
  iOS `pushModule`. A static framework keeps launch time down and is what JetBrains' template uses.
- **An Xcode project, `mobile/iosApp/`**, beside `androidApp`: a SwiftUI `App` whose one view wraps `MainViewController()` in a
  `UIViewControllerRepresentable` (JetBrains' Compose Multiplatform template does exactly this), an `AppDelegate` adaptor for the
  APNs token callbacks, the Notification Service Extension target (§2.4) and an App Group. The Kotlin framework goes in through
  Gradle's `embedAndSignAppleFrameworkForXcode` task in a build phase; no CocoaPods (the Kotlin team treats it as legacy) and no
  SPM package of our own needed, since the app and its framework live in one repository. Kotlin 2.4's Gradle plugin also brings
  SwiftPM *import* (its tasks appeared in this build), which matters only if the Kotlin side ever needs a Swift package.
- **Configuration.** `AppConfig`'s server, version and build id come from an `.xcconfig` (the server overridable for debug, as
  `-Pwhsp.server` is on Android), read from `Info.plist` and passed to `startWhsp`. The development team id and signing stay out
  of the repository: automatic signing with the team in a git-ignored `Local.xcconfig`, and in CI an App Store Connect API key.
- **Bundle id** `dev.whsp.app`, as on Android; the Notification Service Extension's is `dev.whsp.app.notifications`. App Group
  `group.dev.whsp.app`; keychain access group `$(AppIdentifierPrefix)dev.whsp.shared`.
- **The debug catalogue**: a second scheme or a debug-only entry, as `CatalogueActivity` is on Android. Optional for v1.
- **Minimum iOS.** The toolchain's floor is 15.0 (Kotlin 2.4; Compose Multiplatform asks for 14). Proposal: iOS 17, which keeps
  the test matrix small; iOS 16 brings `UIApplication.openNotificationSettingsURLString` and 15 brings interruption levels, both
  used below. The owner decides (§5).
- **Checks.** `scripts/check.sh` adds, on macOS only, `:mobile:shared:compileKotlinIosSimulatorArm64` and the framework link, and
  `xcodebuild build` of the app for the simulator. Simulator UI tests can come later; Roborazzi doesn't cover iOS (§3).

Rough size: 3 to 4 days, most of it the Xcode project, the build phase and the check.

### 2.2 Secure storage: the Keychain behind `SecretStore`

Android seals the session record with AES-256-GCM under an Android Keystore key and keeps the sealed bytes in a no-backup file
(security model 9). iOS's twin is simpler, because the Keychain is already an encrypted store guarded by the Secure Enclave's
keys:

- **One generic-password item** (`kSecClassGenericPassword`, service `dev.whsp.session`) holding the record bytes, with
  `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`: readable after the phone's first unlock since boot (so the Notification
  Service Extension can read it while the phone is locked), never in a backup or moved to another phone. `write` is
  `SecItemUpdate`, or `SecItemAdd` when absent, which replaces the item whole, like Android's rename; `clear` is
  `SecItemDelete`. A `ThisDeviceOnly` item comes back from a backup only onto the same phone, never another
  ([kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly](https://developer.apple.com/documentation/security/ksecattraccessibleafterfirstunlockthisdeviceonly),
  [Restricting keychain item accessibility](https://developer.apple.com/documentation/security/restricting-keychain-item-accessibility)).
- **Shared with the extension** through a keychain access group (`kSecAttrAccessGroup`); a registered App Group can serve as
  one. An item belongs to exactly one group
  ([Sharing access to keychain items](https://developer.apple.com/documentation/security/sharing-access-to-keychain-items-among-a-collection-of-apps),
  [App Groups entitlement](https://developer.apple.com/documentation/bundleresources/entitlements/com.apple.security.application-groups)).
- **Keychain items may outlive the app.** In practice deleting an app has left its items behind, but Apple calls this an
  implementation detail not to rely on either way ([Apple Developer Forums](https://developer.apple.com/forums/thread/36442)). So
  the app clears its items on the first launch after an install, keyed on a flag in `UserDefaults` (which does go with the app),
  and a reinstall never finds an old session. Android has no such case.
- **Why not the Secure Enclave directly.** The Secure Enclave holds only asymmetric private keys (P-256 through the Security
  framework; CryptoKit now adds ML-KEM and ML-DSA), never a symmetric key, and no key can be imported into it, so it can't be a
  drop-in for the Android Keystore's AES-GCM key. It could wrap the record (ECIES with an enclave key,
  `SecKeyCreateEncryptedData` with `.eciesEncryptionCofactorX963SHA256AESGCM`), which ties the record to this phone's hardware
  even if the Keychain database were extracted
  ([Protecting keys with the Secure Enclave](https://developer.apple.com/documentation/security/protecting-keys-with-the-secure-enclave),
  [CryptoKit SecureEnclave](https://developer.apple.com/documentation/cryptokit/secureenclave)). The Keychain's own
  `ThisDeviceOnly` class already gives most of that; the enclave wrap is worth it only together with biometrics (§2.5).
- **Tests.** Keychain calls need a host app and its entitlements, so they run as an XCTest of the app on a simulator, the twin of
  `KeystoreSecretStoreDeviceTest`; nothing in the common tests can cover them.

**As built (I4).** Both items, the session (`dev.whsp.session`) and the device's push keys (`dev.whsp.push`: the P-256 pair and
the auth secret, made once per install by `PushKeyStore`), are in the access group `group.dev.whsp.app`, the App Group both
targets' entitlements name, with `AfterFirstUnlockThisDeviceOnly`. `KeychainItem` (`mobile/push`) is the one piece of Keychain
code, used by the app's `KeychainSecretStore` and by the extension. A third, the update mark (`dev.whsp.update`), holds the
server's minimum version while the app is under it (`KeychainUpdateMark`, design/force-update.md, Push): the extension shows
"Update whsp" in place of a message while it's there, and writes it when one of its own fetches is refused. An item an earlier build left in the app's own group is
moved: on each launch `KeychainSecretStore.prepare` looks for the service's items in any other group, writes one into the
shared group if that is empty, and deletes the strays (on the first launch after an install it deletes them all, the push keys
included, as before). `SharedKeychainTests` checks, in the app on a simulator, that what the app writes is read back through the
group as the extension reads it, that the push keys are made once, and that an old item is moved. Not checked: the extension's
own process reading them, which needs a push on a phone (§4, I4).

Security model 9 gains an iOS paragraph; no wire change. Rough size: 1 to 2 days.

### 2.3 Preferences and the database

- **Preferences** are done (`UserDefaultsPreferences`). One change for the extension: if the NSE needs the device id or the
  push address, they move to `UserDefaults(suiteName: "group.dev.whsp.app")`. It holds no secret, so that's safe.
- **The SQLDelight cache** works as is with `NativeSqliteDriver`, in the app's own container. If the extension is to write what it
  fetched into the cache (so the app opens to it), the database moves into the App Group container (`NativeSqliteDriver` takes a
  `DatabaseConfiguration` with `extendedConfig.basePath`). That brings a known iOS hazard: a suspended app that holds a file lock
  in a shared container is killed by the system (`0xdead10cc`); Apple's remedy is a background task (`beginBackgroundTask`, or
  `ProcessInfo.beginActivity` in an extension) around every write
  ([Apple: SIGKILL and 0xdead10cc](https://developer.apple.com/documentation/xcode/sigkill)). The simpler path is that **the
  extension never writes the cache** and the app syncs from its cursor when it opens, as it already does. Proposal: the simpler
  path.
- **Backups.** Android keeps the cache out of backups (`backup_rules.xml`). On iOS the cache file gets
  `NSURLIsExcludedFromBackupKey`; it holds only ciphertext either way (decision 5).

Rough size: half a day, plus the backup flag.

### 2.4 Push: the part that changes the server

**Why Android's design doesn't carry over.** The Android app gets a data-only FCM message, wakes, syncs and posts its own
notifications (decision 2). iOS's equivalent, a background notification (`content-available: 1`, `apns-push-type: background`),
is a hint the system may hold back or drop: Apple says not to send more than two or three an hour and doesn't guarantee delivery,
the phone keeps only the newest one waiting, it is thrown away if the person force-quits the app, and the app then gets 30 seconds
([Apple: Pushing background updates](https://developer.apple.com/documentation/usernotifications/pushing-background-updates-to-your-app)).
For a notification service that is not good enough.

**What end-to-end-encrypted iOS apps do instead:** a visible alert push with `mutable-content: 1` and a title or body, which the
system hands to the app's **Notification Service Extension** (NSE) before showing it. The NSE has about 30 seconds to replace the
content; if it doesn't finish, the push's own content is shown
([Apple: Modifying content in newly delivered notifications](https://developer.apple.com/documentation/usernotifications/modifying-content-in-newly-delivered-notifications)).
So the push carries a placeholder ("New message", localised through the payload's `loc-key`), and the extension opens the real
message on the phone.

**Two ways for the extension to get the message:**

1. **Fetch it.** The push says only "sync"; the NSE reads the session from the shared keychain, calls `GET /v1/sync` from its
   cursor, opens the newest message with the vault's keys and writes it into the notification. Close to Android's flow, no new
   push payload, but a network round trip inside 30 seconds on a phone that may be on a poor connection, and the cursor must be
   shared with the app.
2. **Carry it, sealed, as the web push already does.** The server already sends browsers the newest message, still sealed to its
   topic, inside a push encrypted for the subscription alone (RFC 8291, `aes128gcm`, padded to one size; `WebPushCrypto.kt`).
   The same for APNs: the device registers a P-256 public key and an auth secret (as `web_push_keys`), the server encrypts the
   same `{"message_count","topic_id","message"}` body for it with the code it has, and puts the result in the APNs payload as
   one Base64 field. Apple sees a fixed-size blob, a placeholder and the priority; the NSE decrypts it with the device's push key,
   opens the message with the topic's key and shows it, with no network at all. A message too long to fit (APNs takes at most
   4 KB) goes without it, and the NSE falls back to fetching, or to the placeholder.

**Proposal: 2, with 1 as its fallback.** It reuses server code and a security argument the project has already made (security
model 8), keeps the extension's work small and offline, and still lets the NSE show something useful when the body is too big.
The padding size drops from the web's 3072 bytes to fit APNs's 4 KB with the `aps` dictionary around it (about 2 KB of message,
so 2.7 KB as Base64; to be measured).

**What the extension needs on the phone.** The session record (shared keychain, §2.2) for the vault's topic keys, the device's
push private key (a second keychain item, made at registration, same accessibility and access group), and nothing else. It never
needs the password. It does need the vault as last fetched, which the record already carries (security model 9).

**What the extension can't do, and its consequences:**

- **It can't drop a notification** unless Apple grants the `com.apple.developer.usernotifications.filtering` entitlement (iOS
  13.3+), asked for by [a request form](https://developer.apple.com/contact/request/notification-service); with it, the NSE
  returns empty content and nothing shows
  ([Apple: filtering entitlement](https://developer.apple.com/documentation/bundleresources/entitlements/com.apple.developer.usernotifications.filtering)).
  Without it, every alert push shows *something*. Muted topics are already filtered on the server (`muted_topic_ids`), so the
  cases left are what only the phone can see: a message expired or already synced into the app, a topic removed or muted here
  since, and (on the fetch path) a message deleted before delivery; all would show. Read state stays on each device (MOBILE.md
  decision 5), so "read elsewhere" isn't one of them. Worth asking Apple for the entitlement; plan without it.
- **Memory.** Apple's documentation gives no figure, but an Apple engineer puts the NSE's limit at 24 MB, counting code, libraries
  and allocations, and going over is a silent kill, not a crash log
  ([Apple Developer Forums](https://developer.apple.com/forums/thread/807554)). A Kotlin/Native framework with Compose in it has no
  place there. The NSE should link a **separate, slim framework** built from `core` and `client` only (a small new Gradle module,
  say `mobile/push`), with a few hundred lines to read the keychain, decrypt the push and open the message. Measured in I0
  (spike 2, iPhone 17 Pro, iOS 27, Release): an extension linking `core` peaks at 3.4 MB, one linking `client` and Ktor (and
  making a request) at 5.6 MB, against 2.1 MB for an empty one; `os_proc_available_memory()` reported about 162 MB free there.
  Both fit even a 24 MB limit, so the fetch fallback can use `client`, and no Swift copy of the crypto is needed.
- **Several messages in one burst.** The server coalesces a burst into one wake-up per device (1 s window), and the web body
  already carries `message_count`. The NSE replaces one notification: it shows the newest message and, when there were more,
  "and 2 more" (the inbox has them all).
- **Priorities.** whsp's five priorities map onto iOS 15's interruption levels: 1 → `passive`, 2 and 3 → `active`, 4 and 5 →
  `timeSensitive` (Xcode's Time Sensitive Notifications capability; the person can turn it off per app). `critical` needs an
  entitlement Apple approves on request, for health and safety uses; not for whsp
  ([Apple: critical](https://developer.apple.com/documentation/usernotifications/unnotificationinterruptionlevel/critical)). The
  payload's documented `interruption-level` key carries it
  ([Apple: Generating a remote notification](https://developer.apple.com/documentation/usernotifications/generating-a-remote-notification));
  `UNMutableNotificationContent` also has the property, but I found no statement that the system honours a level the NSE sets, so
  the server sets it, and the spike checks the NSE route. Apple learns a coarse priority either way, as Google does from FCM's.
  `apns-priority` is 10 for priority 3 and above, 5 below, mirroring FCM's `HIGH`/`NORMAL`.
- **Taking notifications down.** Reading or deleting a message on another device can't touch a notification shown on the
  iPhone until the app runs. When it does (opening, or a later push), `PushWake`'s cancel path becomes
  `removeDeliveredNotifications(withIdentifiers:)`, with the message id kept in each notification's `userInfo` to find it.

**On the server.**

- A third sender beside `FcmSender` and `WebPushSender`, `ApnsSender`, behind the same `PushSender` interface
  (`PushSenders` already maps platforms to senders, and `WakeUp` already carries `newest`).
- **APNs provider API:** HTTP/2 and TLS 1.2+ to `api.push.apple.com` (or `api.sandbox.push.apple.com` for development builds),
  token authentication with the team's `.p8` key as an ES256 JWT (`kid` the 10-character key id, `iss` the team id, `iat`;
  the server already signs ES256 JWTs for VAPID), made again no more often than every 20 minutes and at least every 60. Headers
  `apns-topic: dev.whsp.app`, `apns-push-type: alert`, `apns-priority`, `apns-expiration` (a UNIX time in seconds: the message's
  expiry, as FCM's `ttl`; APNs keeps at most 30 days) and `apns-collapse-id` (at most 64 bytes). A payload is at most 4 KB
  ([Sending notification requests to APNs](https://developer.apple.com/documentation/usernotifications/sending-notification-requests-to-apns),
  [Establishing a token-based connection](https://developer.apple.com/documentation/usernotifications/establishing-a-token-based-connection-to-apns)).
- **HTTP/2 from Kotlin/Native is the server's risk.** APNs takes HTTP/2 only. On macOS the Darwin engine speaks it through
  `URLSession`. On Linux, where `whsp.dev` runs, Ktor's curl engine (3.6.2) ships its own static libcurl with libnghttp2 inside
  (seen in the `linuxArm64` cinterop klib) and doesn't pin an HTTP version, so libcurl's default, HTTP/2 over TLS, should apply.
  Spike 1 (I0) proved it: the curl engine negotiated HTTP/2 with APNs on `linuxArm64` and `linuxX64` with no setting, and a
  real alert push reached a phone (sandbox, `200`). The ES256 provider token came from cryptography-kotlin as it stands.
- **Settings:** `WHSP_APNS_KEY` (path to the `.p8`), `WHSP_APNS_KEY_ID`, `WHSP_APNS_TEAM_ID`, `WHSP_APNS_TOPIC` (the bundle id),
  read in `ServerConfig.fromEnvironment`. Without them iOS devices get nothing, as Android devices get nothing without
  `WHSP_FCM_CREDENTIALS`.
- **Errors:** APNs's `410 Unregistered` and `400 BadDeviceToken` delete the device (but `BadDeviceToken` is also what a token
  sent to the wrong environment gets, so the environment must be right first); `403 ExpiredProviderToken` makes a new JWT and
  tries once more; `429 TooManyProviderTokenUpdates` means the JWT is being remade too often, a bug; other `429` and `5xx` follow
  the existing retry rules
  ([Handling notification responses from APNs](https://developer.apple.com/documentation/usernotifications/handling-notification-responses-from-apns)).

**In the protocol (`docs/PROTOCOL.md` §4, Devices and Push).** `platform: "ios"`, already reserved, becomes real. `push_token` is
the APNs device token as hex, of any length (32 bytes on a phone in I0, but 80 on an iOS 27.2 simulator; Apple says not to
assume one). The device also sends its push keys:
the field `web_push_keys` would be renamed or joined by a general `push_keys` taken for `web` and `ios`. And the server must
know which APNs host a token belongs to: a build signed with a development profile has `aps-environment: development` and its
token works only against the sandbox; TestFlight and App Store builds are `production`
([aps-environment](https://developer.apple.com/documentation/bundleresources/entitlements/aps-environment)). Proposal: `platform` stays
`ios`, and an `apns_environment` of `production` or `development` is required with it. The devices table gains a column for it,
so a numbered migration with `MigrationTest` data. A wire change, so `PROTOCOL.md` in the same commit; no crypto change, since
the payload encryption is the web push's.

**FCM's APNs bridge instead?** Firebase can deliver to iOS too: the app links Firebase's iOS SDK, the team's APNs key is
uploaded to Firebase, and the server sends through the FCM HTTP v1 API it already speaks, with an `apns` block. It saves writing
`ApnsSender`, but it puts Google's SDK into the app and Google's servers in the path of every iOS wake-up, alongside Apple's,
with no gain in what the phone can do: the NSE work is identical. It does work: FCM HTTP v1 has an `apns` block, and Apple apps can
opt into installation-id delivery (`FirebaseMessagingInstallationIdEnabled`), so the server's `fid` targeting would carry over
([FCM v1 messages](https://firebase.google.com/docs/reference/fcm/rest/v1/projects.messages),
[FCM on Apple platforms](https://firebase.google.com/docs/cloud-messaging/ios/get-started)). But there is no Kotlin API for it on
iOS (§3), so the app would drive the Firebase iOS SDK from Swift. Proposal: talk to APNs directly. The
privacy argument (decision 2) is stronger with one push company in the path than two, and the server already has the pieces.

**Self-hosted servers** (PLAN.md M4) are in the same place as on Android: only whoever holds the team's APNs key can wake the
App Store app, so a self-hosted server wakes iPhones only through the push relay.

**Decision 2 changes for iOS, and the docs must say so.** On iOS the push isn't empty: Apple sees a placeholder, a priority and
an opaque, padded blob that only this phone can open. That is the web's model (security model 8), and the alternative (empty
alert pushes and a fetch) leaks the same metadata to Apple with more moving parts.

**As built in the app (I4).** The extension is a few lines of Swift (`WhspNotifications/NotificationService.swift`) around
`PushHandler` in `mobile/push`; `PushReader` there is the logic, in common code with its tests. For each push:

| The push | What shows |
| :--- | :--- |
| Carries its message, in a topic the kept vault has | Title: the message's title, with the topic's name as subtitle, or the topic's name when it has none (as Android's notification). Body: the text. No network |
| `message_count` above 1 | The same, and a last line "and N more" (`push_more`, plural-aware, in the extension's `Localizable.stringsdict`) |
| No `message` (too long to carry) | `GET /v1/account/messages?topic=<id>&limit=1` with the kept session's token, 10 s at most, and the same as above |
| That fetch fails, or the phone is signed out | The placeholder, as it came |
| Not ours: the blob doesn't open, or isn't a payload | The placeholder |
| A topic the kept vault lacks (added on another device since) | The vault is fetched once and looked in again (the vault data key is in the kept record); still unknown, or offline: the placeholder |
| A message already expired by the phone's clock | Quietly (below), titled with the topic's name, body `push_expired`: none of its text |
| A message whose notification already shows (a push sent twice, or two pushes whose fetch found the same newest) | The earlier one is taken down and this one shows quietly, so one remains |
| A topic muted on this phone since it last registered | Quietly |
| The system's time runs out (`serviceExtensionTimeWillExpire`), or 25 s pass | The placeholder |

"Quietly" is the least an extension can do without the filtering entitlement: the notification with no sound and the `passive`
level. It is one function, `unwanted(_:)`; once Apple grants the entitlement, it returns an empty `UNNotificationContent()` and
nothing shows (the entitlement itself is not in the project). The extension keeps the interruption level and the sound the
server set, sets the topic's id as `threadIdentifier` so a topic's notifications gather, and puts the message's id, the topic's
and the expiry in `userInfo` (`NoticeInfo`) for the tap and for taking down; each push also takes down the notifications whose
expiry has passed. It never needs the password, and it writes nothing: the app's cursor and cache are the app's.

Known edges: the Time Sensitive Notifications capability isn't in the entitlements yet (it must be on the App ID first), so
until it is the system shows a `time-sensitive` push as `active`; expiry is judged by the phone's clock; a tap with no
connection opens a message the app hasn't synced, which shows as gone until it has; and when both the extension and the app's
own sync (`PushWake`, when a push finds the app running) see a message, `IosNotifier` posts nothing if a notification with that
message id is already delivered, but the two can still cross within the same second.

Rough size: server 5 to 8 days (the HTTP/2 spike, `ApnsSender` with its JWT and errors, the registration change, the migration,
tests with a fake sender, `PROTOCOL.md`); app 6 to 10 days (registration and `PushService`, the slim NSE framework, the NSE in
Swift around it, the shared keychain and App Group, notification categories and taps, interruption levels, memory measured on a
phone).

### 2.5 Face ID and Touch ID

`docs/PASSKEYS.md` (§4, native C) proposes biometric unlock on Android first: a second Keystore key that needs a fingerprint per
use, the record sealed under it, and "lock" keeping the sealed record instead of deleting it. The iOS twin:

- **The record in a keychain item with an access control**, `SecAccessControlCreateWithFlags(…,
  kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly, .biometryCurrentSet, …)`: Face ID or Touch ID on every read, and the item
  becomes unreadable when a face or finger is added or removed, as `setInvalidatedByBiometricEnrollment(true)` does on Android.
  `.biometryAny` survives re-enrolment and `.userPresence` is biometrics or the passcode; the same choice the owner has on Android
  (`DEVICE_CREDENTIAL`). The prompt comes from `LocalAuthentication` (`LAContext`); without `NSFaceIDUsageDescription` in
  `Info.plist` the system refuses Face ID
  ([biometryCurrentSet](https://developer.apple.com/documentation/security/secaccesscontrolcreateflags/biometrycurrentset),
  [biometryAny](https://developer.apple.com/documentation/security/secaccesscontrolcreateflags/biometryany),
  [userPresence](https://developer.apple.com/documentation/security/secaccesscontrolcreateflags/userpresence),
  [Logging a user in with Face ID or Touch ID](https://developer.apple.com/documentation/localauthentication/logging-a-user-into-your-app-with-face-id-or-touch-id)).
- **It collides with the extension.** An item that needs Face ID can't be read by the NSE in the background, so a phone with
  biometric lock on would show only placeholders. The way out is the web's (security model 8, the second setting): keep a
  separate, background-readable item holding only the **unmuted topics' keys** for the extension, and put the session token and
  `vault_data_key` behind Face ID. Someone with the phone's storage could then read those topics, not sign in. This is a design
  decision for the owner; Android will meet the same question if it ever moves to per-use biometrics with a push that decrypts.
- **Passkeys (PASSKEYS.md, B).** iOS 18+ returns PRF to apps through `ASAuthorizationPlatformPublicKeyCredentialProvider` for
  iCloud Keychain passkeys (PASSKEYS.md §3), and the app must be associated with the relying party through
  `webcredentials:whsp.dev` in its associated domains (§2.7). Same self-hosting hazard as Android's `assetlinks.json`. After P1.

Rough size: 2 to 4 days, after Android's, and the extension's question settled first.

### 2.6 The human check at sign-up

Built in I2 as proposed below: `HumanCheckFrame.ios.kt`, with the page's messages read by common code (`HumanCheckMessage.kt`)
that Android shares. Turnstile passes inside `WKWebView` with the test keys, so App Attest and the web fallback aren't needed.

Android shows the server's `/human-check` page in a WebView and the page posts its result through `window.whspApp.postMessage`,
a listener Android allows for the page's origin only (security model 9).

- **iOS: a `WKWebView` in a `UIKitView`**, loading the same page. WebKit's channel is
  `window.webkit.messageHandlers.whspApp.postMessage`, not `window.whspApp`, so either the page learns the second name or the app
  injects a `WKUserScript` at document start that defines `window.whspApp` to forward to it. Proposal: the user script, main
  frame only, so the page stays as it is. The handler checks `message.frameInfo.isMainFrame` and
  `message.frameInfo.securityOrigin` against the server's origin before taking a token, the twin of Android's origin check
  ([WKScriptMessageHandler](https://developer.apple.com/documentation/webkit/wkscriptmessagehandler),
  [WKFrameInfo.securityOrigin](https://developer.apple.com/documentation/webkit/wkframeinfo/securityorigin)).
- **Turnstile inside a web view** is Cloudflare's supported route on mobile ("Turnstile does not run natively"), provided
  JavaScript and DOM storage are on, `challenges.cloudflare.com`, `about:blank` and `about:srcdoc` can load, cookies and storage
  persist, and the user agent doesn't change mid-session
  ([Cloudflare: Turnstile mobile implementation](https://developers.cloudflare.com/turnstile/get-started/mobile-implementation/)).
  `WKWebView`'s default data store meets those. It already passes in Android's WebView with the test keys (MOBILE.md A2); iOS
  needs the same test.
- **App Attest as a fallback** (`DCAppAttestService`) proves a request comes from a genuine copy of the app on genuine Apple
  hardware, not that a human is there. The server would verify a CBOR attestation (`fmt` `apple-appattest`), an `x5c` chain to
  Apple's App Attest root, a nonce bound to its challenge, the app id and a counter, and keep each key's counter for later
  assertions ([Validating apps that connect to your server](https://developer.apple.com/documentation/devicecheck/validating-apps-that-connect-to-your-server)).
  Apple says to let unsupported devices through gracefully (it's off on Macs running iPhone apps, for one), so it can't be a hard
  gate, and keys don't survive a reinstall
  ([Establishing your app's integrity](https://developer.apple.com/documentation/devicecheck/establishing-your-app-s-integrity),
  [isSupported](https://developer.apple.com/documentation/devicecheck/dcappattestservice/issupported)). Fair across platforms
  would also mean Play Integrity on Android. Proposal: not for v1. If Turnstile in `WKWebView` works,
  use it; if it doesn't, sign-up on iOS can fall back to the web (`whsp.dev/app/sign-up` in Safari), then sign in in the app.

Rough size: 2 to 3 days with its test against Turnstile's test keys.

### 2.7 Everything else

- **Fonts and resources.** Compose Multiplatform resources (`composeResources/font`, `files`, `values/strings.xml`) are packed
  into the framework's bundle and work on iOS as on Android; nothing to port. Inter and JetBrains Mono are under the SIL Open Font
  Licence, which allows bundling in an app; Lucide's icons are ISC. Their licence texts are already in
  `composeResources/files/licences`. Compose's iOS text rendering differs a little from Android's (font hinting and line
  heights): the components should be measured on a simulator against the web, as `AGENTS.md` asks for Android.
- **Licences in About.** The AboutLibraries Android plugin writes the JSON into Android resources only. For iOS, the
  multiplatform plugin (or a Gradle task) writes the same JSON into `composeResources/files`, and `LicenceSource` reads it with
  `Res.readBytes`: one source for both platforms (§3).
- **The status bar** (`SystemBars`): Compose on iOS takes its style from the hosting view controller, so the host overrides
  `preferredStatusBarStyle` from the theme the app reports.
- **Notification permission.** Calf's notification permission already covers iOS (`UNUserNotificationCenter
  requestAuthorization`); `rememberNotificationSettings` reads `getNotificationSettings` and opens
  `UIApplication.openNotificationSettingsURLString`.
- **The recovery page** opens in an `SFSafariViewController` (the Custom Tab's twin), so `rememberWebUriHandler` gets a real
  `actual`.
- **Deep links and universal links.** The app needs none for v1: a notification's tap is handled in process. Associated domains:
  the app's entitlements name `webcredentials:whsp.dev`, so password AutoFill offers whsp.dev's saved passwords in its sign-in
  (and, later, passkeys). Apple's CDN fetches `https://whsp.dev/.well-known/apple-app-site-association` (no file extension, a
  valid certificate, no redirect), which `whsp-server` serves as JSON from `WHSP_APPLE_APP_IDS` beside Android's
  `assetlinks.json` (PROTOCOL.md §3, §6); `StaticFiles` refuses paths starting with `.`, so it's a route of its own. The App ID
  needs the Associated Domains capability for signing. `applinks:whsp.dev` (QR sign-in, PLAN.md M3) would add `applinks` to the
  same file
  ([Supporting associated domains](https://developer.apple.com/documentation/xcode/supporting-associated-domains),
  [Supporting passkeys](https://developer.apple.com/documentation/authenticationservices/supporting-passkeys)).
- **Debug builds against a local server.** iOS blocks plain `http://` (App Transport Security); a debug build allows local
  networking with `NSAllowsLocalNetworking`, the twin of Android's debug `network_security_config.xml`, and asks for local network
  access on a device.

### 2.8 App Store review

All from the [App Review Guidelines](https://developer.apple.com/app-store/review/guidelines/) unless linked otherwise.

- **Account deletion inside the app** (5.1.1(v): an app that creates accounts must let them be deleted in the app): done in A7
  (Settings, Delete account).
- **A demo account for review** (2.1(a): sign-in details "and turn on your back-end service"). The app is useless without an
  account, so the review notes carry one on `whsp.dev`, with a topic that has messages and a way to send one (`whsp pub`, or the
  web app). 4.2 asks for more than a repackaged website; a native inbox with push clears that.
- **Encryption export compliance.** `ITSAppUsesNonExemptEncryption` in `Info.plist` answers App Store Connect's question once
  instead of on every upload. Apple's table of what to upload: nothing for encryption limited to what's in Apple's operating
  system; a French encryption declaration (for distribution in France) for industry-standard algorithms the app brings itself;
  a US CCATS as well for proprietary ones
  ([Complying with encryption export regulations](https://developer.apple.com/documentation/security/complying-with-encryption-export-regulations),
  [Export compliance documentation](https://developer.apple.com/help/app-store-connect/reference/app-information/export-compliance-documentation-for-encryption)).
  whsp encrypts end to end with standard algorithms (AES-256-GCM, P-256 ECDH, HKDF, PBKDF2) and, on iOS, cryptography-kotlin
  hands them to Apple's own frameworks (§3), which argues for the first row; an end-to-end messaging feature may still be
  "non-exempt", and the US annual self-classification report to BIS may apply
  ([BIS: annual self-classification](https://www.bis.gov/learn-support/encryption-controls/annual-self-classification)).
  **This is a legal classification**: the owner should have it checked before answering (§5).
- **Privacy labels and the privacy manifest.** A `PrivacyInfo.xcprivacy` in the app and one in the extension. Apps missing
  required reasons have been refused since May 2024
  ([Privacy manifest files](https://developer.apple.com/documentation/bundleresources/privacy-manifest-files),
  [Required-reason APIs](https://developer.apple.com/documentation/bundleresources/describing-use-of-required-reason-api),
  [NSPrivacyAccessedAPIType](https://developer.apple.com/documentation/bundleresources/app-privacy-configuration/nsprivacyaccessedapitypes/nsprivacyaccessedapitype)).
  As built:
  - **Tracking:** none, and no tracking domains, in both.
  - **Data collected** (the app's manifest; the extension's list is empty, since it sends nothing the app doesn't): the **email
    address**, and a **device ID**, which is how the APNs device token is declared, the nearest of Apple's types to a token
    the server keeps to reach one phone. Both linked to the account, for app functionality, not for tracking. Nothing for
    analytics or advertising. Messages, topic names and the vault are not declared: Apple counts as collected what the
    developer can read, and those leave the phone only as ciphertext. This is what the site's privacy policy says (`web/`,
    Privacy), and the App Store's privacy label must say the same, as Android's data-safety form does (R-A2).
  - **Required-reason APIs**, from the sources and from the symbols the Release binaries import (`nm -u`) and the selectors
    they name (`strings`), for the simulator and for a phone. The app: **user defaults**, `CA92.1` (the app's own defaults:
    `UserDefaultsPreferences` and `KeychainSecretStore`'s first-run mark use `NSUserDefaults.standardUserDefaults`; the App
    Group shares Keychain items, not defaults, so `1C8F.1` doesn't apply), and **file timestamps**, `C617.1` (files in the
    app's own container: no whsp code reads a timestamp, but the linked libraries import `stat` and `fstat`, and
    `attributesOfItemAtPath:error:` is named). Not declared, because nothing imports or names them: system boot time
    (`mach_absolute_time`, `systemUptime`; the clocks used are `clock_gettime` and `CACurrentMediaTime`, which aren't listed),
    disk space (`statfs`, `statvfs`, the volume capacity keys) and the active keyboard (`activeInputModes`). The extension
    imports and names none of them, so its list is empty. A library upgrade can change this: scan again when Compose, Ktor,
    SQLDelight or Kotlin moves.
  - **One thing the scan found that isn't a required-reason API:** the app's binary refers to `AVCaptureDevice`. It
    comes with Kotlin/Native's bindings for AVFoundation, which are linked whole (every capture delegate protocol is there,
    used or not); whsp never opens the camera or the microphone, and Calf's notifications module is the only permissions code
    in the graph. App Store Connect looks for such references and can ask for an `NSCameraUsageDescription` after an upload
    (ITMS-90683). Other Compose Multiplatform apps carry the same reference, so it is unlikely; it is known only after the
    first upload. If it asks, find what pulls AVFoundation in before writing a purpose string for a camera the app never
    opens.
- **The EU's Digital Services Act.** Every developer declares a trader status in App Store Connect; apps without one have been
  removed from EU storefronts since 17 February 2025, and a trader's phone number and email are shown on the product page
  ([Apple: DSA trader requirements](https://developer.apple.com/help/app-store-connect/manage-compliance-information/manage-european-union-digital-services-act-trader-requirements/),
  [Apple news](https://developer.apple.com/news/?id=einwn76m)). Whether whsp's owner is a trader is a legal question (§5).
- **The iOS minimum after release**, only for a release that needs it (older apps would get something wrong; its PLAN.md item
  says so). Once the App Store has shown the version (Ready for Distribution and released) for 24 h, with the deployment target
  unchanged from the version it replaces (a raised one would strand phones that can't update), set `WHSP_MIN_IOS_VERSION` to it
  on whsp.dev and restart: older apps then show Update whsp (docs/PROTOCOL.md §3, Client versions). Never automatic.
- **SDK and Xcode floor.** Since 28 April 2026 uploads must be built with Xcode 26 and the iOS 26 SDK or later; this machine has
  Xcode 27.2 ([Apple: upcoming requirements](https://developer.apple.com/news/upcoming-requirements/)). Apple raises it each
  spring.

## 3. Library check

Every library in the app's graph publishes `iosArm64` and `iosSimulatorArm64` artefacts at the version in
`gradle/libs.versions.toml` (checked on Maven Central), and the init-script link in §1 proves they link together. Nothing needs
replacing. The ones that need care are marked.

| Library | Version | iOS | Notes | Source |
| :--- | :--- | :--- | :--- | :--- |
| Compose Multiplatform | 1.13.0 | Yes, stable since 1.8.0 (May 2025) | iOS 14+; `ComposeUIViewController` and `ComposeUIViewConfiguration` are stable API. Text input, the caret, the context menu and VoiceOver are still fixed release by release (1.13.0 alone fixes about ten). `CADisableMinimumFrameDurationOnPhone` must be in `Info.plist`. `UIKitView` hosts a `WKWebView` | [1.8.0 release](https://blog.jetbrains.com/kotlin/2025/05/compose-multiplatform-1-8-0-released-compose-multiplatform-for-ios-is-stable-and-production-ready/), [1.13.0 notes](https://github.com/JetBrains/compose-multiplatform/releases/tag/v1.13.0), [UIKit integration](https://kotlinlang.org/docs/multiplatform/compose-uikit-integration.html), [iOS accessibility](https://kotlinlang.org/docs/multiplatform/compose-ios-accessibility.html) |
| compose-unstyled | 1.49.1 | Yes | | [Maven Central](https://repo1.maven.org/maven2/com/composables/compose-unstyled-iosarm64/maven-metadata.xml) |
| Calf permissions (notifications) | 0.14.0 | Yes | `UNUserNotificationCenter`; no `Info.plist` key needed | [Calf docs](https://mohamedrejeb.github.io/Calf/permissions/) |
| Navigation 3 (JetBrains) / lifecycle | 1.2.0 / 2.11.0 | Yes | The versions Compose 1.13.0 pins | [1.13.0 notes](https://github.com/JetBrains/compose-multiplatform/releases/tag/v1.13.0), [Maven Central](https://repo1.maven.org/maven2/org/jetbrains/androidx/lifecycle/) |
| Koin | 4.2.2 | Yes | Swift can't call the reified `get<T>()`: the `startWhsp` entry point and any lookup Swift needs live in `iosMain` | [Koin KMP](https://insert-koin.io/docs/reference/koin-mp/kmp) |
| cryptography-kotlin (`provider-optimal`) | 0.6.0 | Yes, **with care** | On iOS "optimal" is CryptoKit, with CommonCrypto behind it: AES-GCM and ECDH come from CryptoKit (128-bit tags only, which is what whsp uses), PBKDF2 from CommonCrypto, HKDF from either. The same providers as the macOS CLI, whose tests pass the vectors, but the vectors have never run on iOS: `:core:iosSimulatorArm64Test` should join the checks. CryptoKit pulls Swift libraries from a path under `/Applications/Xcode.app`; the library's Gradle plugin (`configureSwiftLinkerOpts`) fixes builds where Xcode lives elsewhere | [Providers](https://github.com/whyoleg/cryptography-kotlin/blob/0.6.0/docs/getting-started/providers/index.md), [operations](https://whyoleg.github.io/cryptography-kotlin/primitives/operations/) |
| SQLDelight `native-driver` | 2.4.1 | Yes | Database in Application Support by default; an App Group path through SQLiter's `extendedConfig.basePath` (read in the source; extensions aren't documented) | [Native SQLite](https://sqldelight.github.io/sqldelight/2.1.0/native_sqlite/), [SQLiter configuration](https://github.com/touchlab/SQLiter/blob/main/website/docs/usage/configuration.mdx) |
| Ktor client, Darwin engine | 3.6.2 | Yes | `NSURLSession`: HTTP/2 and WebSockets, which the account socket needs | [Ktor engines](https://ktor.io/docs/client-engines.html) |
| Kermit | 2.2.0 | Yes | iOS default `XcodeSeverityWriter` over `os_log`, which trims long strings | [Kermit iOS logging](https://kermit.touchlab.co/docs/IOS_LOGGING) |
| Roborazzi | 1.81.0 | **Experimental** | `roborazzi-compose-ios` in `appleTest`, `runComposeUiTest` with `captureRoboImage(filePath = …)` for each shot, `recordRoborazziIosSimulatorArm64` / `verify…`; drawn through CoreGraphics. No Robolectric, no automatic names. Proposal: keep Android's screenshots as the pin for shared components and add iOS shots only for what differs (text metrics, the status bar) | [Roborazzi README](https://github.com/takahirom/roborazzi#experimental-feature-ios-support) |
| AboutLibraries | 15.3.0 | Yes, by hand | The multiplatform plugin's `exportLibraryDefinitionsIosArm64` writes the JSON into a generated compose resources directory for `iosMain`. Its task for a target collects nothing by default (the target's name matches no configuration), so `mobile/shared` points it at `metadataIosMain` | [AboutLibraries](https://github.com/mikepenz/AboutLibraries) |
| Firebase Messaging | (BOM 35.2.0, Android) | **Android only** | No Kotlin artefact for iOS: only the Firebase iOS SDK through SPM (Firebase stopped publishing CocoaPods in October 2026), or GitLive's wrapper with little coverage. Not needed if the server talks to APNs (§2.4) | [Firebase install methods](https://firebase.google.com/docs/ios/installation-methods), [GitLive SDK](https://github.com/GitLiveApp/firebase-kotlin-sdk) |
| `androidx.webkit`, `androidx.browser`, `androidx.activity`, `koin-android`, `sqldelight android-driver` | | Android only, by design | Already in `androidMain`; their iOS twins are `WKWebView`, `SFSafariViewController`, the host app, plain Koin and the native driver | |
| Kotlin/Native | 2.4.21 | Yes | Kotlin 2.4.0 raised the iOS floor to 15.0 and made the concurrent mark-sweep collector the default; `kotlin.native.binary.pagedAllocator=false` is the documented setting for tight memory limits (the NSE). Swift export is Beta in Kotlin 2.5.0 (iOS 18+); the Objective-C framework stays the default, and the two must not be linked into one target | [What's new in 2.4](https://kotlinlang.org/docs/whatsnew24.html), [Memory manager](https://kotlinlang.org/docs/native-memory-manager.html), [Swift export](https://kotlinlang.org/docs/native-swift-export.html), [Direct integration](https://kotlinlang.org/docs/multiplatform/multiplatform-direct-integration.html) |

The curl engine's HTTP/2 (for APNs from Linux): Ktor lists HTTP/2 for curl and bundles libcurl 8.20.0 with nghttp2 and OpenSSL
([libcurl.def](https://github.com/ktorio/ktor/blob/main/ktor-client/ktor-client-curl/desktop/interop/libcurl.def)), never sets
`CURLOPT_HTTP_VERSION`, and libcurl's default negotiates HTTP/2 over TLS
([CURLOPT_HTTP_VERSION](https://curl.se/libcurl/c/CURLOPT_HTTP_VERSION.html)). Reading, not proof: spike 1 (§4).

## 4. A phased plan

Sizes are working days for one person who knows this code, and are rough. Apple's review and the developer account's
enrolment add calendar time on top.

**Phase I0: accounts and spikes (done).** Before any app work, settle the two things that could change the plan. Neither did:
the results are in §2.4 (Memory, HTTP/2) and the Risks below.

- Enrolling in the Apple Developer Program isn't needed: the owner's existing paid team signs whsp (§1, The Xcode project), and
  automatic signing registers `dev.whsp.app` on the first device build. For push, the owner has made the APNs key (`.p8`, kept
  outside the repository like the App Store Connect key) and registered both App IDs by hand: `dev.whsp.app` with Push
  Notifications and App Groups, and `dev.whsp.app.notifications` with App Groups only, both in the App Group
  `group.dev.whsp.app`. The filtering entitlement, once Apple grants it, goes on the extension's.
- **Spike 1, APNs from `whsp-server` on Linux:** a throwaway sender, HTTP/2 through the curl engine, an ES256 provider token, one
  alert push to the sandbox reaching a development build on a phone. Settles the server's biggest unknown.
- **Spike 2, the extension's memory:** a Notification Service Extension linking a framework built from `core` and `client`,
  decrypting a sealed test message, measured in Instruments on the oldest phone the app will support. Settles the app's biggest
  unknown; if it doesn't fit, the extension's work moves to Swift with CryptoKit (AES-GCM, P-256 ECDH and HKDF are all there),
  pinned by `protocol/test-vectors.json` like the web's.
- **Spike 3, Turnstile in `WKWebView`** with the test keys, as A2 did on Android. Done with I2: it passes.

**Phase I1: the app runs on a simulator (done).** The framework export and entry point, `mobile/iosApp` with SwiftUI, the
build phase, `AppConfig` from the xcconfig, `KeychainSecretStore` with its XCTest, `SystemBars`, `rememberNotificationSettings`,
`rememberWebUriHandler` (Safari view), `LicenceSource` from compose resources, and the iOS vectors, compile, link and
`xcodebuild` steps in `scripts/check.sh` on macOS. Sign-up, sign-in, the live inbox over the account socket, Settings, About,
Lock and Delete account work on a simulator against a local `whsp-server` (§1).

**Phase I2: sign-up (done).** `HumanCheckFrame` on `WKWebView` with the origin-checked handler; security model 9 gains its
iOS sentences.

**Phase I3: push on the server (done).** `ApnsSender`, the `apns_environment` and push keys in the device registration,
the migration, the settings, `--check-push` for APNs, `docs/PROTOCOL.md` §4 and the security model's wording of decision 2 for
iOS. Its tests run against a stand-in for APNs; Apple's own answers to a real provider token and a real device token are
part of I4's phone check.

**Phase I4: push in the app (built; a phone check is left).** `PushService` on APNs (the token from the app delegate, the push
keys made and kept in the keychain), `Notifier` on `UNUserNotificationCenter` with taps feeding `OpenRequests`, the extension and
its slim framework, interruption levels, the placeholder strings, taking notifications down (§1, §2.2 and §2.4, As built). Ask
Apple for the filtering entitlement; it can take weeks.

Checked on a simulator with I3's server and Apple's sandbox (§1, On a simulator): a real push starting the extension, the
extension's own process reading the shared Keychain items, and a notification it made opening its message. Checked
on an iPhone 17 Pro with a signed Debug build (automatic signing, the team's profiles) against a local server and Apple's
sandbox: the phone registered with its push keys from the shared Keychain, pushes at priorities 1, 3 and 5 each showed their
title and text with the app in the background, with the phone locked and with the app force-quit; a notification the
extension made, tapped with the app force-quit, started it and opened its message; and with the app in front the messages
arrived with no notification (the rule then; now only while the inbox list on screen shows them, not checked on the phone yet).
Not checked yet: the push arriving after a restart and before the first unlock; the fetch fallback on a
poor connection inside the time limit; the extension's memory with `client` and a vault fetch; a `production` token reaching
the production APNs host; and the levels and
sounds per priority, once Time Sensitive is on the App ID and in `Whsp.entitlements`.

**Phase I5: release (the repository's part is built; the owner's is left, plus review).** Built (§1, The Xcode project, and
§2.8): whsp's one version in the app and the extension (`docs/MOBILE.md`, R-A3) with a build number given per upload, the two
privacy manifests, iPhone and iPad, `scripts/ios.sh release` with its release check, `scripts/ios.sh archive`, and the fastlane
lanes `ios appstore_archive` and `ios appstore_testflight`. Nothing has been signed for distribution or uploaded.

What is left is the owner's, in this order on release day. The declarations are made in the owner's name, and this is general
information, not legal advice (§5, question 7):

1. **Export compliance** (§2.8). Decide, with someone qualified, whether whsp's encryption is exempt. Then either answer App
   Store Connect's question for each build (a build waits as "Missing Compliance" until it is answered), or answer once by
   adding `ITSAppUsesNonExemptEncryption` to `mobile/iosApp/Whsp/Info.plist`: `<false/>` if exempt; `<true/>` if not, with the
   documents Apple then asks for uploaded in App Store Connect and the code it gives back as
   `ITSEncryptionExportComplianceCode`. The key is deliberately not in the repository: it is the declaration.
2. **The DSA trader status**, in App Store Connect, before the app can be offered in the EU.
3. **The App Store Connect record:** a new app with the bundle id `dev.whsp.app` (the lanes stop without it), its name,
   primary language, category, age rating, price and the privacy policy's address (`https://whsp.dev/privacy`).
4. **Privacy labels** (App Privacy): data collected, the email address and a device ID, both linked to the person, for app
   functionality, neither used for tracking; nothing else. The same as the manifests (§2.8) and as Play's data-safety form.
5. **Signing.** `DEVELOPMENT_TEAM` in `mobile/iosApp/Local.xcconfig`, and Xcode signed in to that team (Settings, Accounts)
   with a role that may make a distribution certificate.
6. **Upload:** `ASC_KEY_ID`, `ASC_ISSUER_ID` and `ASC_KEY_FILEPATH` in the environment, then
   `LC_ALL=en_GB.UTF-8 bundle exec fastlane ios appstore_testflight`. Read what App Store Connect emails after the first upload:
   it is where a missing purpose string would be reported (§2.8, the `AVCaptureDevice` reference).
7. **The phone check** I4 left, on the TestFlight build: it is the first build with a `production` token.
8. **TestFlight:** testers (an external group needs Apple's beta review and the test information filled in), for a few weeks.
9. **For review:** screenshots (the iPhone and iPad sizes App Store Connect asks for, uploaded by `fastlane ios appstore_screenshots`), the
   description and keywords, and the review notes with a demo account on `whsp.dev` that has a topic with messages and a way
   to send one (§2.8). Then submit.

Waiting on Apple, and one line each once it answers:

- **Time Sensitive Notifications.** Turn the capability on for the App ID `dev.whsp.app` (Certificates, Identifiers &
  Profiles), then add `<key>com.apple.developer.usernotifications.time-sensitive</key><true/>` to
  `mobile/iosApp/Whsp/Whsp.entitlements`. Until then a `time-sensitive` push shows as `active` (§2.4, Known edges).
- **The filtering entitlement.** Once Apple grants it and it is on the App ID `dev.whsp.app.notifications`:
  `<key>com.apple.developer.usernotifications.filtering</key><true/>` in
  `mobile/iosApp/WhspNotifications/WhspNotifications.entitlements`, and
  `unwanted(_:)` returning an empty content (§2.4, As built).

**Later:** Face ID unlock (§2.5, after Android's and after the extension's question), passkeys with PRF (after P1), universal
links (with M3), the push relay for self-hosted servers (M4).

**In all:** about five to seven weeks of work to a first App Store release, of which push is half. The order matters more than
the sizes: the spikes first, because either of the first two failing changes the design.

**Risks**

- **The extension's memory** (spike 2): measured at 3.4 to 5.6 MB on an iPhone 17 Pro, so small now. Still unmeasured: an older
  phone, and iOS 17 or 18, where the limit may be the 24 MB once reported; check once on the oldest supported phone.
- **HTTP/2 to APNs from Linux** (spike 1): settled, it works. Not reached in the spike: `ExpiredProviderToken`,
  `TooManyProviderTokenUpdates`, `410 Unregistered` and production APNs, which I3's tests and first release cover.
- **Every push shows something.** Without the filtering entitlement a message expired, already synced, deleted before delivery,
  or in a topic removed or muted on the phone since, still shows on the iPhone.
- **Notification tests need a device.** Push and the extension can't be tested in the simulator end to end with real APNs; a
  manual check per release, as A8 has for FCM.
- **One more platform's look to keep.** Compose draws the same components, but text metrics and scroll physics differ on iOS,
  and Roborazzi's screenshots pin Android only. People on iPhones expect the swipe-back gesture and the system's text editing
  menus, which Compose's iOS layer provides with its own quirks.
- **Toolchain drift.** The 317 linker warnings about Kotlin/Native's caches with Xcode 27.2 are harmless today, but iOS builds
  tie the project to Xcode releases: a new Xcode can break a Kotlin version, and Apple raises the minimum SDK for submissions
  every spring.

## 5. Open questions for the owner

1. **Is iOS for v1.x, or after the Android release settles?** Nothing above blocks Android; the plan can wait.
2. **Push payload:** carry the sealed newest message in the push (§2.4, option 2, the web's model, needs a protocol change) or
   push an empty alert and fetch (option 1)? The proposal is 2 with 1 as fallback. *Decided (December 2026): 2, with 1 as
   its fallback.*
3. **APNs directly, or through FCM's bridge?** The proposal is directly: one push company in the path, no Firebase SDK in the
   iOS app. *Decided (December 2026): APNs directly.*
4. **Face ID and the extension (§2.5):** when biometric lock is on, may the extension keep the unmuted topics' keys readable in
   the background (notifications keep their text), or should notifications fall back to the placeholder? *Deferred by the owner
   (December 2026): Face ID comes later, so this waits for it.*
5. **Minimum iOS version.** *Decided (December 2026): iOS 17.*
6. **Sign-up on iOS if Turnstile in a web view fails:** send people to the web to sign up, or build App Attest (and Play Integrity
   for Android) on the server?
7. **Trader status under the EU Digital Services Act**, and the export-compliance answers: these are legal declarations made in
   App Store Connect in the owner's name, and should be checked with someone qualified before they're made. This document gives
   general information, not legal advice.
8. **Costs:** the Apple Developer Program fee each year; a Mac to build on (the owner's own Mac does today; a CI Mac
   is extra); CI for iOS (GitHub's macOS runners bill per minute at a higher rate than Linux; Xcode Cloud includes some hours with
   the membership). Published prices, December 2026: the Apple Developer Program is USD 99 a year or the local equivalent shown
   at enrolment (Apple publishes no euro figure), with 25 Xcode Cloud hours a month included
   ([Apple: What's included](https://developer.apple.com/programs/whats-included/)); more Xcode Cloud is USD 49.99 a month for
   100 hours ([Xcode Cloud](https://developer.apple.com/xcode-cloud/)); GitHub's standard macOS runner is USD 0.062 a minute
   against 0.006 for Linux, so a 15-minute iOS build costs about USD 0.93
   ([GitHub: runner pricing](https://docs.github.com/en/billing/reference/actions-runner-pricing)). For a project this size the
   included Xcode Cloud hours, or the owner's Mac, likely cover it; a release build per week is far inside 25 hours.
