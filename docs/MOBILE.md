# Mobile v1: the Android app, end to end

The plan for whsp's first mobile app: Android built and shipped, iOS set up in the shared code but not developed. Items have IDs for
commits and handoffs; when one is done it moves to `git log`, and this file keeps the decisions. Phases run in order: each one's
"done" is what the next one builds on.

## What the app is

- **An account is required, and the app makes one.** The first screen is sign-in, with **Create an account** beside it; nothing
  works without an account. Sign-up is in the app from v1 (A2): the keys are made on the phone, the human check passes, and the
  one-time recovery key is shown with share (the web's has copy and save). "Forgot your password" opens the web app's
  recovery (`whsp.dev/app/recover`) in a Custom Tab for now.
- **Home is the message list**, live over the account WebSocket while the app is open and woken by **Firebase Cloud Messaging
  (FCM) from day one** while it isn't.
- **Filters:** by topic, by priority (high and urgent only), unread only, by tag, and text search over the decrypted messages.
- **Send a test** from a topic: title, message and priority in a sheet, sealed on the phone and kept for the server's default
  lifetime. No separate send screen: the topic's sheet does it with one screen less (the web keeps the full form).
- **Topics:** list, add, rename, mute, delete; each topic's publish key and a `whsp pub` line, to copy or share. Never the secret
  key or the topic id.
- **Settings** is a list of ordinary setting rows: **Server** (showing `whsp.dev`), notifications (system permission,
  per-priority channels), the theme, lock, sign out, delete account, and About. The Server row looks like every other setting, a label with its value and a
  chevron; opening it says that choosing your own server is coming soon, rather than the row being greyed out.
- **About**: the app's name, version and build ID, then the licences, scrollable underneath (whsp's own, PolyForm Strict 1.0.0
  with two additional permissions, then every third-party library's, the fonts and the icons), each opening its full text in the
  app, offline. Nothing else.
- **Empty states teach.** With no messages yet, home says where messages come from and opens Topics: **Add topic** with none,
  **Open topics** when they're all muted or quiet, where a topic's screen has its publish key, its `whsp pub` line and **Send a
  test message**.
- **The website's design language**, as closely as Compose allows: the same tokens, type, borders and components (phase L).
- **Both themes, free, from v1.** Settings has the web's three-way theme choice (`ThemeToggle`): System, Light and Dark, System
  by default and followed live as the system changes; the pick is kept on the phone. Every screen is pinned in both themes by
  the screenshot tests. The launcher icon is the brand, not the theme: the mark in the accent on the dark canvas.

## Decisions

1. **The app talks to `whsp.dev` only, for now.** Only the published app holds the Firebase credentials that can wake it, so a
   self-hosted server can't push to it until the push relay exists (PLAN.md M4). That's why the Server setting only says it's
   coming soon. Debug builds take any server, for development against a local `whsp-server`.
2. **A push carries no message.** FCM gets a data-only wake-up: no topic, no title, no ciphertext. The app wakes, fetches what's
   new from whsp.dev (S1), decrypts and shows the notifications itself. Google learns only that this phone got something, and when.
   Wake-ups for one account collapse into one (`collapse_key`), so a burst of 50 messages costs one wake-up and one sync.
   On iOS this can't hold, since a silent push isn't reliable there: an iPhone's push is the web's (a placeholder, a priority and
   a padded blob only that phone can open), which its Notification Service Extension opens (`docs/IOS.md` §2.4).
3. **Push priority follows message priority.** Messages of priority 3 and above go as high-priority FCM (it can wake a phone in
   Doze); 1 and 2 as normal priority. Android deprioritises an app whose high-priority pushes don't end in a visible notification,
   so **a device tells the server which topics it has muted** and gets no wake-up for them. That's new metadata on the server (which
   topic ids a device ignores), listed in the security model next to the rest.
4. **Keys at rest on the phone.** The session token and `vault_data_key` are stored encrypted under an Android Keystore key, so the
   app opens without the password each time. The web keeps keys in memory only; the phone is a device the user carries and locks.
   Unlocking with a fingerprint or face can come later.
5. **The phone caches ciphertext, not plaintext.** Messages are stored exactly as the server sends them and decrypted in memory for
   display, search and notifications. A stolen backup or a copied database holds what the server holds and nothing more. Read
   state is per device and never leaves it.
6. **Delta sync for both clients (S1).** The server keeps a cursor per account; a client asks for "everything since my cursor" and
   gets new messages and removals, in pages. The web uses it too, with its own ciphertext cache (S4), so a reload or reconnect
   fetches only what changed instead of every stored message. Paging (decision 10) covers the rest of PLAN.md W6.
7. **iOS runs, with its half of push.** The shared module is also the static framework `WhspShared`, hosted by a SwiftUI app in
   `mobile/iosApp` (an XcodeGen project; `docs/IOS.md` §1). It signs up and in, syncs live, and has Settings, About, Lock and
   Delete account, with the Keychain behind `SecretStore`, and its sign-up passes the human check in a `WKWebView`. It registers
   for push with APNs, and its Notification Service Extension, on the slim framework `WhspPush` (`mobile/push`), opens a push on
   the phone; a push from the server and a check on a phone are still to come (`docs/IOS.md` §4, I3 and I4). The checks build it
   for the simulator and run its tests, `mobile/push`'s and `core`'s vectors on one, on macOS.
8. **Minimum Android 8.0 (API 26)**, targeting the newest API installed. App id `dev.whsp.app`.
9. **Same repository, `mobile/`.** The app builds against `core` directly, a wire change stays one commit across server, web and
   app, and `protocol/test-vectors.json` has one home. Satellite repositories stay for distribution only (the Homebrew tap, the
   Linux packages). `settings.gradle.kts` includes the mobile modules only when an Android SDK is found, so the server and CLI
   build without one; `scripts/lint.sh` and the checks skip them with a message. Releases are tagged per product
   (`cli-v1.2.0`, `android-v1.0.0`), and CI, once there is one, runs the Android jobs only when `mobile/` or `core/` change.
10. **Paging, on the web and in the app: nothing is decrypted all at once.** The list fetches and decrypts one page (about 50
    messages, newest first) and the next older page only as the reader scrolls near the end of it. A first load in a new browser
    or on a new phone fetches the newest page, not the whole history; older pages come from the server as they're needed and
    stay in the cache. Deltas (decision 6) keep the top of the list current; pages fill it downwards. Pages far off screen
    drop their plaintext and are decrypted again from the cache if the reader scrolls back, so a long scroll doesn't grow without
    bound.
    - **Filters by topic and by priority** run on the server (it can see both), so a filtered list pages the same way.
    - **Text search and tags** are inside the encryption, so they run on the device over decrypted pages: the matches already
      loaded show at once, and the search carries on through older pages a page at a time, with its progress shown and a way to
      stop it. Every match stays open, so after about 200 the search pauses and goes on only when asked, for as many again
      (`SEARCH_MATCHES`, the same on both): one that finds nearly everything doesn't decrypt the whole history.
    - **A wake-up or a live event** decrypts only the new messages, never the rest of the list.
    - **How the next page is asked for.** In the app, endless scroll: the lazy list loads the next page as its end comes near, as
      Android lists do. On the web, both: a **Load older messages** button ends the list, and it presses itself when it scrolls
      into view (an `IntersectionObserver`). Mouse and touch readers just scroll. Keyboard and screen-reader users get a real
      button to reach and press, and when a page fails to load, the same button retries it. A polite live region says how
      many messages were added, and the end of the history says so instead of the button.
11. **Ktor for networking, in one API client the CLI and the app share.** A Kotlin Multiplatform module, `client/`, holds every
    call to the server: auth, the vault, topics, publish, sync and history, the account WebSocket, the wire models and the
    error codes. It runs on Ktor's client with kotlinx.serialization, on each platform's own engine: OkHttp on Android (HTTP/2,
    the system's TLS, solid WebSockets), Darwin on macOS and iOS, curl on Linux. The CLI's calls move into it first (A0), so a
    wire change is made once and both clients' tests cover it. No Retrofit (Android only). The app's graph is wired with
    **Koin** (multiplatform, no code generation): a repository takes what it needs in its constructor, the modules in
    `dev.whsp.di` say what gets what, and each platform adds its own module (the keystore, storage) through `expect`/`actual`.

## Conventions

How `mobile/` is laid out and written, so each screen added in phase A looks like the last.

- **Packages** under `dev.whsp.ui`: `theme` (`WhspTheme`, and `Tokens.kt` generated from `design/tokens.json`), `icons`
  (`Lucide.kt`, generated), `components.<group>` for the design system (`brand`, `button`, `code`, `device`, `feedback`, `field`,
  `message`, `navigation`, `overlay`, `selection`, `surface`, `text`, `topic`; `modifier` for the shared borders and the touch target,
  `platform` for `expect`/`actual`), and one package per feature (`catalogue` now; `signin`, `inbox`, `topics` with phase A).
- **One component per file**, named after it, with its private sizes and helpers; an enum or data class it takes (`ButtonVariant`,
  `MessageAction`) has its own file. A helper another file needs is `internal`, never public.
- **Components are stateless**: values in, events out (`onDelete`, `onCheckedChange`), `modifier: Modifier = Modifier` as the first
  optional parameter (compose-rules checks). They never see a ViewModel.
- **MVVM per feature**: `XViewModel` (the multiplatform androidx `ViewModel`) holds `val uiState: StateFlow<XUiState>` and takes
  events as functions (`onThemesChange`); what must survive the process being stopped goes in its `SavedStateHandle`.
  `XRoute` gets the ViewModel (`koinViewModel()`) and collects the state with `collectAsStateWithLifecycle`; `XScreen(uiState,
  onEvent…)` is stateless, and the screenshot tests and previews draw it. State that belongs to one element (a field's text, an
  open dialog) stays in the composable.
- **`XUiState`**: a screen that waits on something is a sealed interface, `Loading`, `Success(…)` and `Error(…)` (an error carries
  a `StringResource`, not text); a screen that loads nothing is a data class. Both are `@Immutable`.
- **No text in Kotlin.** Every word a person reads or hears is in `composeResources/values/strings.xml` and reached with
  `stringResource` (`pluralStringResource` for counts); a translation is `values-<language>/strings.xml`. `HardcodedTextTest`
  fails on a string literal with a letter in it outside its short list of exceptions; a `const val` is a name for a machine (a
  wire field, a storage key) and is left out, and so is a log line's text (`log.w(e) { "…" }`), which only Logcat shows.
  `TranslationParityTest` checks every `values-*/strings.xml` against `values/strings.xml` (keys, numbered format arguments,
  CLDR plural quantities, typography) and checks that Android's `locales_config.xml`
  (`mobile/androidApp/src/main/res/xml/locales_config.xml`) and iOS's `CFBundleLocalizations` (`mobile/iosApp/Whsp/Info.plist`)
  declare the exact same set of locales (`en-GB` plus every `values-*` folder) so per-app language settings list them. Android
  notification channel labels (`AndroidNotifier.refreshChannels`) are refreshed at launch and on locale changes
  (`LocaleChangedReceiver`), and Roborazzi language screenshot checks verify layouts do not clip or wrap badly in translated
  locales.
- **Password managers.** A credential field says what it holds through `TextField`/`PasswordField`'s `contentType` (sign-in:
  `Username + EmailAddress` and `Password`; sign-up: `NewUsername + EmailAddress` and `NewPassword`); every other field
  (recovery key check, search, topic names, send) has none, so a password manager never offers to fill or overwrite it there.
  Android reads the semantics; Compose Multiplatform 1.13 ignores them on iOS, so `platform/AutofillIme` also sets UIKit's
  `textContentType` through `PlatformImeOptions`. A screen left without signing in (back, switching to the other form) calls
  `LocalAutofillManager.current?.cancel()`, so Android offers to save only after a sign-in or sign-up succeeded. The app and
  whsp.dev share saved passwords only while the server serves `/.well-known/assetlinks.json` and
  `apple-app-site-association` (`WHSP_ANDROID_APPS`, `WHSP_APPLE_APP_IDS`).
- **The catalogue stays.** Debug builds keep it (`CatalogueActivity` in `androidApp/src/debug`) in a task of its own beside the
  app (`MainActivity`), under the app icon's long-press menu as "whsp ui" or by `adb shell am start -n
  dev.whsp.app/.CatalogueActivity`; it has no launcher entry, so opening the package by its launcher intent always starts the
  app. Release builds don't have it. A new component gets its catalogue section, in both themes, in the same change, and so
  its screenshots.
- **Tests**: a ViewModel is tested on its own with a real `SavedStateHandle` (no mocks); a screen or component by its Roborazzi
  screenshot.
- **Data** (the API client, the cache, the keystore) lives in `dev.whsp.data` as repositories a ViewModel takes in its
  constructor; Koin builds them (`dev.whsp.di`) and a route gets its ViewModel with `koinViewModel()`. Platform code (the Android
  Keystore, the database driver, the human check's web view) sits behind a common interface or an `expect`, with its `actual` in
  each platform's source set and its binding in that platform's `platformModule`.
- **`mobile/push`** is what the iPhone's Notification Service Extension links, as the framework `WhspPush`: `core` and `client`
  only, never Compose, Koin or SQLDelight, because an extension has little memory. `mobile/shared` exports it too, so what both
  processes do (the Keychain items, the push keys) is written once. Its logic is common code with fakes for the network
  (`PushReader`, `PushFetch`); the words the extension shows are in the extension's `Localizable` files, the placeholder's in
  the app's, and `HardcodedTextTest` reads this module as well.
- **Navigation**: Navigation 3, one back stack of `AppKey`s (`dev.whsp.ui.app`), each entry with its own saved state and
  ViewModels. A key carries ids only, never a secret or a message's text.

## Logging

The app logs to Logcat with Kermit through `WhspLog` (`client/`, `Logs.kt`), which the CLI shares. `WhspApplication` starts it:
debug builds log Debug and up, release builds Warn and up. Get one with `WhspLog.logger(LogTag.X)`, never Kermit's global `Logger`.

- **Every failure is logged where it's caught**, with its exception, so its causes show: a screen's (`errorMessage` logs each one
  it turns into words, under `Ui`), a retry or reconnect, and a silent fallback. A `catch` that drops an exception says why in a
  comment. A `CancellationException` the caller should get is rethrown first, never logged.
- **Levels.** Error: a bug, an exception nothing expected. Warn: a failure a person sees or that loses something (no connection
  on a screen, a server error, a sealed session that won't open, push registration refused). Info: an expected failure the app
  handles (a wrong password, offline reconnects, a request that failed on the wire). Debug: the routine (sockets opening and
  closing, a reconnect's wait, a refused request's status).
- **Tags**, one per area (`LogTag`): `Api` (each request that fails, by method and path, ids left out), `Socket` (the WebSockets),
  `Session` (signing in and out, the sealed session, the vault), `Sync` (the inbox's cache and the account socket's reconnects),
  `Push` (FCM and wake-ups), `Secrets` (the Keystore) and `Ui` (what a screen says went wrong).
- **Never logged**: passwords, keys of any kind (`auth_key`, `vault_data_key`, topic, publish and secret keys), tokens, recovery
  keys, push tokens and installation ids, a message's title or body, email addresses, and query strings. Lines are written
  without them, and every line passes through one rule, `redact` in `client/` (`Redaction.kt`), on its way to Logcat: it keeps the
  prefix of a `whsp_…` key or token and drops the rest, drops emails, bearer tokens, a URL's query string and user info, and long
  random runs (ids and keys in base64 or hex), and keeps only the class of an `IllegalArgumentException` (a
  `SerializationException` among them), whose message quotes what it couldn't read. `RedactionTest` pins it: a failed login
  logs which request failed and why, and neither the email nor the auth key.
- **The CLI** logs nothing unless `WHSP_LOG` is `debug`, `info`, `warn` or `error`, and then to standard error, redacted the same way.

## Phase L: design language and components (first)

The app can only look like the website if the website's look is written down and built as components on both sides.

L1 to L3 are done: `design/LANGUAGE.md` holds the rules and the component inventory, `scripts/sync-tokens.mjs` writes
`Tokens.kt` beside `tokens.css`, and the components live in `mobile/shared` (`dev.whsp.ui.components`), shown by the debug app's
catalogue and pinned by Roborazzi screenshots (`mobile/shared/src/androidHostTest/screenshots`).

- **L4** The web side of the same inventory (PLAN.md W9): one component per look, the same names. `design/LANGUAGE.md`
  (Findings) lists where the web disagrees with itself; the owner picks a side for each.
- **L5** is done: the live dot is a component on both sides, `LiveStatus.svelte` and `feedback/LiveStatus.kt`.

## Phase S: sync and push on the server

- **S1** delta sync and **S1b** history pages are done: `docs/PROTOCOL.md` §3, Sync and History.
- **S2** devices is done: `docs/PROTOCOL.md` §4, Devices. A device row belongs to its session (signing out, a revoked session and
  a deleted account remove it), a push token to one row, and a row not registered again for 60 days is pruned. Tokens rotate
  (`onNewToken`) through the same `PUT`. The app calls it through `client/`: `AccountClient.registerDevice` and `removeDevice`,
  with an install's id from `AccountClient.newDeviceId()`.
- **S3** the FCM sender is done: `docs/PROTOCOL.md` §4, Push. A publish queues the wake-up and never waits on FCM; bursts coalesce
  per account. `whsp-server --check-push` gets a real access token with `WHSP_FCM_CREDENTIALS`; sending to a phone waits for the
  app's handler (A-phase).
- **S4** is done: the web keeps a ciphertext cache and the cursor in IndexedDB (`docs/ARCHITECTURE.md`, Security model 8), pages
  its inbox as decision 10 says, and searches over opened pages (PLAN.md W6, done with it).
- **Risk first** is settled: cryptography-kotlin 0.6.0 signs RS256 (`RSA.PKCS1` with SHA-256, the key from the service account's
  PKCS#8 PEM) with Apple's provider on macOS, tested, and a real access token came back from Google. On Linux it's OpenSSL 3's: the
  server compiles and links there, but hasn't signed on a Linux host yet (PLAN.md R1).

## Phase A: the Android app

- **A0** is done: `client/` (decision 11) holds every call the CLI makes, which uses it with no change in behaviour, and adds
  S1's `sync` (pages until `more` is false), S1b's `history` and the account socket (`follow`: the replay from a cursor, then live
  changes, each with its cursor), tested against the real server. Targets: macOS and Linux, Android where an Android SDK is
  found, iOS declared. A2 and A3 build on `AccountClient` and `whspHttpClient()`.

- **A1** is done: `mobile/` (Compose Multiplatform, `mobile/shared` and `androidApp`, iOS declared only), with ktlint, detekt (and
  compose-rules), Android lint and warnings as errors; `core` builds for Android and passes `protocol/test-vectors.json` on the
  JVM and on a device (`:core:connectedAndroidDeviceTest`, run by hand with an emulator); the app has its graph (Koin), its back
  stack (Navigation 3) and the theme, and a debug build takes any server (`-Pwhsp.server=…`, README).
- **A2** is done: sign-in and unlock with each step of the key derivation shown; sign-up as the web's, with `GET /v1/config`
  first, the password meter, the human check, and the recovery key shown once with Share, typed back
  before the app goes on (no save to a file: on a phone it would stay on the phone); the session sealed by the Keystore (decision
  4, security model 9), lock and sign-out, and Forgot password opening `/app/recover` in a Custom Tab. The human check is the
  server's `/human-check` page in a WebView (proven on the emulator with Turnstile's test keys), drawn in software, since a
  hardware-drawn WebView's first frame stalled the whole app for seconds on the emulator. The signed-in home is a placeholder with
  Lock and Sign out until A4. Screens move with Android's own activity transitions.
- **A3** is done: the ciphertext cache and cursor in SQLDelight (`whsp-cache.db`, `data/SqlMessageCache.kt`, the web cache's
  contract tests ported, plus a phone-only read flag) and `data/InboxSync.kt`: the account socket while the app is showing (its
  replay is S1, then live), reconnecting with backoff from one second to a minute, `cursor_expired` clearing the cache and
  starting again, `invalid_token` locking; history through S1b a page at a time below each filter's floor (decision 10), as the
  web's `page()`. A topic made elsewhere fetches the vault apart from the socket, and the message that revealed it opens once the
  vault has its key. A push running S1 comes with A6. Messages expire
  here too, offline (docs/PROTOCOL.md §3, Sync, Expiry on the client): the cache stores `expires_at_ms` and the clock's offset from
  the server's `Date` (`data/ServerClock.kt`, measured on every answer), hides a message from pages, lookups and the unread count
  the moment it's due, and deletes it a day later unless the server removed it first (never by the clock while the socket is
  live); a timer wakes for the next one due and the cache is checked again on each return to the foreground. A notification
  comes down at its message's expiry on its own (`setTimeoutAfter`). The cache's schema is pinned (`databases/1.db`) and changed by numbered migrations the driver runs; version
  2 added the expiry and the offset, leaving messages cached before it with no expiry (the server removes them in time, and
  dropping them would lose their read flags).
- **A4** is done: home is the inbox (`ui/inbox`): the live dot, the search (words and `#tags`, on the phone over opened messages,
  then on through older pages with its progress and Stop), filter chips (unread, high and up, each topic, the muted ones last, dashed with a bell-off: picked, a muted topic's messages
  show under a note with **Unmute**), and the
  messages newest first, grouped by day, in a lazy list that opens a page as it comes near and lets far-off pages' plaintext go
  (decision 10). A row opens the message on its own (`ui/message`, marking it read: the read flag stays on the phone), as a
  page headed by its title, its text selectable to copy; swiped, it's deleted or marked read, both also accessibility actions. Empty states teach: no topics, all muted, nothing unread, no match, and
  an empty list (A5 points them at Topics). No pull to refresh: the socket replays everything missed each time the app comes back. Nothing shows half-made:
  a filter's rows replace the old ones in one step once the first of them are open, a live message joins once it's open, and only
  past 250 ms does the list say it's opening (dimming the old rows, or a spinner when there are none).
- **A5** is done: topics in the app (`ui/topics`, `ui/topic`, `data/Topics.kt`), reached from a **Topics** button in the inbox's
  top bar. Add makes the keys on the phone and saves the vault (`client`'s `editVault`, retried on `vault_conflict`); rename,
  mute (which also updates S2's `muted_topic_ids`) and delete (asked first) save it the same way, and a vault a newer whsp saved
  opens Update whsp (`ui/update`, design/force-update.md), as the server's minimum version does (a debug build can claim an older
  version to try it: `-Pwhsp.claimVersion`, `WHSP_DEBUG_CLAIMED_VERSION`). A topic's screen gives its publish key and `whsp pub`
  line to copy or share (`platform/ShareText.kt`) and sends a test from a sheet (`PriorityPicker`). On a tablet Topics and a
  topic share the screen, as the inbox and a message do. The inbox's empty states open Topics instead of the web app.
- **A6** is done: push (decision 2) through FCM. The build reads Firebase's settings from the project's `google-services.json`
  outside the repository (README), so the app builds without it, with no wake-ups. The app registers with FCM only once someone signs in
  (auto-init is off), by Firebase installation id (registration tokens are deprecated), and `data/PushRegistrar.kt` registers the device (S2) after signing in, on each new installation id, when the vault's
  muted topics change and on starting at most once a day, with the phone's model as its name; signing out unregisters from FCM (the
  server drops the device with the session). A wake-up (`WhspMessagingService`, `data/PushWake.kt`) runs S1 with the session the
  keystore holds, opens what's new and posts a notification for each new unread message of an unmuted topic; a topic made
  elsewhere fetches the vault first. In the foreground the same goes for what the socket or a push's sync adds (one code path, so
  a message posts once), except a message the reader sees arrive: one an inbox list on screen shows, by its filters (topic, high
  only) and search (the inbox itself on a phone, or the list pane on a tablet, a message open beside it or not; not Settings or a
  message alone; `data/InboxVisibility.kt`). Locked, the app has no keys, so nothing is posted
  even in the foreground: a known gap, as Android has no extension to show a push without the app. One channel per priority,
  shared by the platforms
  (`data/MessageChannel.kt`, named in the strings); Android maps each to a system channel (max and high may pop up, default sounds,
  low is silent, min sits folded); reading or deleting a message takes its notification down, and a
  tap opens it. The permission is asked for on the inbox the first time it opens after sign-in (Android 13 and later; iOS too),
  through Calf's permissions (`ui/inbox/NotificationPrompt.kt`, chosen over moko-permissions, which has had no release since
  2025). After a refusal a card on the inbox says what notifications are for and that the server never reads them, asking again
  while the system still will and then opening the system's settings for the app; "Not now" hides it for good, and Settings'
  notifications row stays the way back. The manifest removes `AD_ID`, whatever a library asks for. Installation-id delivery needs a recent
  Google Play services (firebase-messaging 26.0.2 asks for version code 261200000 or later).
- **A7** is done: Settings as ordinary rows (`navigation/SettingRow.kt`): the Server row (the server's host, opening a "coming
  soon" sheet), notifications (on or off, opening the system's settings for the app, where A6's channels are), the theme
  (System, Light, Dark, kept in the app's preferences), Lock, Sign out and **Delete account** (the password again, then
  `DELETE /v1/account` as the web's Account page does, ending at sign-in saying so; Google Play and the App Store both require
  deletion started inside the app); About with name, version, build ID (the git commit; the build number with R-A3) and the
  scrollable licences: whsp's own (the repository's `LICENSE`, its copy in `files/licences` named by `index.json`'s `own`, and
  the build fails when the copy differs from it) and every library the app is built with, written by the
  AboutLibraries plugin from the dependencies on each build (offline: names, versions and licence links), with the fonts and the
  icons. Each opens its licence's full text: the texts are checked into `composeResources/files/licences`, listed by its
  `index.json` (Apache-2.0's text once, each MIT and BSD library's own LICENSE with its copyright, Kotlin's NOTICE, Google's SDK
  licence as a link), and the build fails when a library's licence has none (`mobile/licences.gradle.kts` says how to add one).
  The screen joins a paragraph's wrapped lines so it reads on a phone; only whitespace changes.
- **Devices** (PLAN.md L5, `design/devices.html`): Settings' account card opens with the account's devices counted against the
  server's `max_device_count` ("2 of 3" with pips; "5 of ∞" with no limit, never full: the app has no number of its own). The
  screen (`ui/devices/`) lists them from `GET /v1/account/devices`, each name opened here with `vault_data_key`, this device
  first; × asks, then removes one, which signs it out there. When the server refuses this device with `device_limit` the inbox's
  notifications card says the account is full and opens Devices, where the device inactive the longest comes first with
  **Replace**; Settings' Notifications row opens the same choice as a sheet. Replacing removes that device and registers this
  one again at once (`WakeUps.retry`). Never automatic.
- **A8** End to end on the emulator against a local `whsp-server`: sign in, see a message published with `whsp pub` arrive live,
  delete it on the web and see it vanish, filters, About. FCM itself can't run locally: S3 is tested with a fake sender, and one
  manual check with a development Firebase project proves the real path.
- **A9** is done: tablets and foldables, by the window's width, never the kind of device, so a folded phone, split screen and a
  narrowed window get the phone's layout. From 800 dp (an upright tablet) the inbox and a message share the screen
  (`app/ListDetail.kt`, a Navigation 3 scene over the same back stack): the list at 340 dp (400 dp from 960 dp), a hairline, then
  the message across the rest, with no back arrow and Delete top right. The open message's row is selected (the elevated surface
  in a strong frame, its priority rule kept); with nothing open the right side says so, so nothing is opened, and marked read,
  before it's picked. One cursor at a time: on the open message's heading in its priority's colour, or on "Inbox". Opening
  another message takes the open one's place, so Back goes to the inbox. Topics and a topic share the screen the same way, and a
  topic just added opens beside the list at once (on a phone the list stays, the new row in it). On a foldable held open the split sits on the fold
  (Jetpack WindowManager); the open message is on the back stack, so turning, folding and unfolding keep it open. Every other
  screen keeps its one column, bar included, at most 512 dp wide and centred (the web's `max-w-lg`, so the app and the site match
  on a wide screen), and so do the inbox on its own and sheets. Pinned at 1280 x 800 dp by `TabletScreenshotTest`.

## Later

Considered for the app and agreed, but not in v1.

- **Fingerprint or face unlock**, on top of the Keystore-wrapped session (decision 4).
- **A home-screen widget** with the newest messages.
- **Lock-screen privacy**: notifications that say "New message in servers" on the lock screen and show the text only once
  unlocked.
- **Do Not Disturb**: letting max-priority messages through when the user allows it. The channels per priority themselves are v1
  (A6).
- **Share into whsp**: text shared from any app, sealed on the phone and published to a chosen topic.
- **Offline state**: a quiet "offline" in place of the live dot, while the cache keeps showing what's saved.
- **Recovery in the app** instead of the web's, in a Custom Tab.
- **iOS** (decision 7): researched in `docs/IOS.md`.

## Phase R: release on Google Play

- **R-A1** Signing (upload key outside the repo, `mobile/key.properties`), Play App Signing, closed testing (Play's `alpha`
  track) and internal testing. `bundle exec fastlane android play_closed` (with an Android SDK in `ANDROID_HOME`) builds the signed
  bundle with the next version code Play hasn't seen (`-Pwhsp.versionCode`) and uploads it as a draft release, reviewed and sent
  from the Play Console. Its release notes are each language's `changelogs/default.txt` in `mobile/store/metadata/android/`,
  written by hand before each release (500 characters). Version code 1 went up this way on 2026-12-06, before R8 was on. Release builds run R8 (code and
  resource shrinking: the dex went from 32 MB to 4 MB); the libraries' keep rules cover kotlinx.serialization, and
  `proguard-rules.pro` takes only what the app needs beyond them. A change that adds reflection, a `@Serializable` class looked up
  by name, or a WebView bridge is checked on a release build on a device. Still to do: testers, and sending it for review.
- **R-A2** The Play data-safety form and a privacy policy page on whsp.dev that say exactly what decisions 2, 3 and 5 say.
- **R-A3** One version for whsp, shared by the apps and the CLI: `major.minor.patch`, shown in the store and in About. The
  Android app's first release is **1.0.1**; the CLI's `whsp --version` and the iPhone app take the version current when they
  ship. Not dates: a date makes a quiet few months look abandoned. It lives in `gradle.properties` (`whsp.version`), read by the
  Android build, fastlane, the CLI and the iPhone app (`scripts/ios.sh generate` copies it into Xcode's `MARKETING_VERSION`:
  `docs/IOS.md` §1, The Xcode project). Play's version code, a separate counter, goes up with every upload (R-A1), as the
  iPhone app's build number does on App Store Connect. Still to do: a tag per release. Raising the version cuts the app's change log in
  the same commit: `node scripts/sync-changelog.mjs cut app` (What's new, `design/changelog.md`).
- **R-A4** The listing's screenshots. The phone set is drawn by `StoreScreenshotTest` from the real screens and the sample account
  in `StoreSamples.kt`, in listing order, into `mobile/store/screenshots/phone` (1080 x 2400; local and git-ignored, drawn only
  with `-Proborazzi.test.record=true`, never verified). Still to do: a notification-shade shot captured on an emulator, the captions and backgrounds laid over the set (9:16 at
  1080 x 1920 or more, the size Play's recommendations ask for), and the feature graphic (1024 x 500, not on near-black). Play
  doesn't require tablet screenshots; A9's layouts are there to shoot if they're wanted.
- **R-A5** The listing goes up from the command line with fastlane's `supply` (`fastlane/Fastfile`, which also holds the iPhone
  app's lanes, `bundle exec fastlane ios <lane>`: `docs/IOS.md` §1, Uploads).
  `bundle install` once (into `vendor/bundle`), then `bundle exec fastlane android <lane>` with a UTF-8 locale
  (`LC_ALL=en_GB.UTF-8`): `play_pull` downloads the live listing into `mobile/store/metadata/android/<locale>/` (local, never
  committed, like `listing.md`; it won't overwrite a folder that exists, and before the first build it saves no release notes),
  `play_images` copies the framed renders from `mobile/store/framed/play/<locale>` into each listing's images (every language
  rendered, or `locale:<code>`; the foldable's go up as the 7 inch tablet's, Play having no place of their own for them).
  The screenshots' words are in `mobile/store/locales/<code>.json`: `StoreScreenshotTest` draws the screens from them and
  `node mobile/store/frames/render.cjs [code …]` frames them. `play_check` validates without changing anything, and `play_listing` uploads the texts and
  the images that changed, screenshots in filename order. Those two need a release on the closed track (R-A1): supply ties a
  listing upload to one, though Play doesn't. A translated listing is another locale folder; one without images
  keeps the graphics Play has for it. `play_internal` builds the signed bundle with the next version code and puts it on internal
  testing, rolled out at once with its release notes: on the testers' phones (the email list in the Play Console, Testing,
  Internal testing, each tester opting in once through its link) in minutes, without review. `play_release` is the release:
  the same, then that build and its notes promoted to production, where Google reviews it and rolls it out to everyone.
  `play_production` promotes a build already tested, from internal testing unless `from:alpha`, the newest there unless
  `version_code:<n>` is given (`validate_only:true` to dry-run); it stays on its testing track too. 1.0.1 went out that way, from closed testing.
  `play_apk` downloads the universal APK Play makes from the newest production build (signed with Play's key) into
  `build/dist/whsp-<version>-android.apk`, for the release beside the CLI's archives (`scripts/dist.sh`). The service account (`play-publisher` in the Firebase project) has its key at
  `~/.config/whsp/play/service-account.json`, or wherever `SUPPLY_JSON_KEY` says.
- **R-A6** The Android minimum, only for a release that needs it (older apps would get something wrong: a format, a kind, a route
  they misuse; its PLAN.md item says so). Once the version has been at 100 % in production on Play for 24 h, and its `minSdk`
  is no higher than the version it replaces (a raised floor would strand phones that can't update), set
  `WHSP_MIN_ANDROID_VERSION` to it on whsp.dev and restart: older apps then show Update whsp (docs/PROTOCOL.md §3, Client
  versions). Never automatic.

## What the owner provides

- A Firebase project for whsp (one for development, one for production is cleaner) and its Android app registration. The
  `google-services.json` and the server's service-account file are never pasted into a chat or committed; they're placed on disk
  and pointed at by the build and by `WHSP_FCM_CREDENTIALS`.
- A Google Play developer account, for phase R, and a service account in Google Cloud with the Google Play Android Developer API
  on, invited in the Play Console (Users and permissions) with access to the app's store listing. Its JSON key stays on disk
  outside the repository, never in a chat or in git.

## Order

L1 → L2 → L3 (with L4 on the web) → S4 → the RS256 check → S2 → S3 → A0 → A1 → A2 → A3 → A4 → A5 → A6 → A7 → A8 → A9 → R. Everything in
phase A waits for L3. A0 needs only S1 and S1b, so it can run beside S4 and the FCM work.
