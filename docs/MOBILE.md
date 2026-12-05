# Mobile v1: the Android app, end to end

The plan for whsp's first mobile app: Android built and shipped, iOS set up in the shared code but not developed. Items have IDs for
commits and handoffs; when one is done it moves to `git log`, and this file keeps the decisions. Phases run in order: each one's
"done" is what the next one builds on.

## What the app is

- **Sign-in is required.** The first screen is sign-in; nothing works without an account. "Create an account" and "Forgot your
  password" open the web app (`whsp.dev/app/sign-up`, `/app/recover`) in a Custom Tab, so sign-up's human check and the one-time
  recovery key stay in one place. Sign-up inside the app can come later.
- **Home is the message list**, live over the account WebSocket while the app is open and woken by **Firebase Cloud Messaging
  (FCM) from day one** while it isn't.
- **Filters:** by topic, by priority (high and urgent only), unread only, by tag, and text search over the decrypted messages.
- **A send screen**, like the web app's: pick a topic, title, body, priority and lifetime; sealed on the phone.
- **Topics:** list, add, rename, mute, delete; each topic's publish key with a `whsp pub` snippet to copy.
- **Settings:** notifications (system permission, per-priority channels), sign out, and **About**: the app's name, version and
  build ID, then the licences, scrollable underneath (whsp's own, then every third-party library's), and a greyed-out **Change
  server** row marked **Coming soon**.
- **Empty states teach.** With no messages yet, home says where messages come from: the web app (`whsp.dev/app`), this app's send
  screen, and the CLI, with a copyable `whsp pub "backup finished"` and a **Send a test message** button.
- **The website's design language**, as closely as Compose allows: the same tokens, type, borders and components (phase L).

## Decisions

1. **The app talks to `whsp.dev` only, for now.** Only the published app holds the Firebase credentials that can wake it, so a
   self-hosted server can't push to it until the push relay exists (PLAN.md M4). That's why Change server is greyed out. Debug
   builds take any server, for development against a local `whsp-server`.
2. **A push carries no message.** FCM gets a data-only wake-up: no topic, no title, no ciphertext. The app wakes, fetches what's
   new from whsp.dev (S1), decrypts and shows the notifications itself. Google learns only that this phone got something, and when.
   Wake-ups for one account collapse into one (`collapse_key`), so a burst of 50 messages costs one wake-up and one sync.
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
7. **iOS is set up, not developed.** The shared module declares the iOS targets and keeps platform code behind interfaces, so iOS
   stays possible; there's no Xcode project, no iOS build in the checks and no iOS behaviour to test.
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
      stop it.
    - **A wake-up or a live event** decrypts only the new messages, never the rest of the list.
    - **How the next page is asked for.** In the app, endless scroll: the lazy list loads the next page as its end comes near, as
      Android lists do. On the web, both: a **Load older messages** button ends the list, and it presses itself when it scrolls
      into view (an `IntersectionObserver`). Mouse and touch readers just scroll. Keyboard and screen-reader users get a real
      button to reach and press, and when a page fails to load, the same button retries it. A polite live region says how
      many messages were added, and the end of the history says so instead of the button.

## Phase L: design language and components (first)

The app can only look like the website if the website's look is written down and built as components on both sides.

- **L1** `design/LANGUAGE.md`: the "Precision Terminal" rules in one place: tokens, type scale (JetBrains Mono for chrome, Inter for
  message text), spacing, hairlines and the 2 px accent, states (hover, focus, pressed, disabled, error), motion (the cursor
  blink, the live dot, reduced motion), icons (Lucide at 1.5 px), dark and paper-light, and the voice of the copy. Written from
  what the web already does; where the web is inconsistent, it decides.
- **L2** Tokens to Compose: `design/tokens.json` generates a Kotlin `WhspTheme` (colours, type, spacing, shapes), as
  `scripts/sync-tokens.mjs` already does for CSS, so one edit changes both.
- **L3** The component inventory, built in Compose on `compose-unstyled` in the shared module, each matching its web twin: Logo,
  Cursor, Button (primary, secondary, ghost, destructive), TextField and PasswordField, Tag, hairline Card with the top accent,
  MessageCard, TopicRow, PageHeading, FormAlert, EmptyState, Tabs, Toggle, Dialog and bottom sheet, Busy, CodeBlock with copy.
  A catalogue screen in debug builds shows every component in both themes, and screenshot tests pin them.
- **L4** The web side of the same inventory (PLAN.md W9): one component per look, the same names.

## Phase S: sync and push on the server

- **S1** Delta sync. Every message gets a sequence number; removals (deleted, trimmed past 200, expired) leave a tombstone kept for
  the longest lifetime (`WHSP_MAX_TTL`), after which the message would have expired anyway. `GET /v1/account/sync?since=<cursor>`
  returns new messages and removals for the account's topics in pages (`more` until done) and the next cursor; a cursor older than
  the tombstones gets a named error and the client starts over. The account WebSocket takes `since` too, replays the delta, then
  streams, and every live event carries its cursor so a client can store it. Responses are gzip-compressed. Documented in
  PROTOCOL.md, codes in the Errors table, names checked by `ApiConventionsTest`.
- **S1b** History pages (decision 10): `GET /v1/account/messages?before=<seq>&limit=<n>`, newest first, with optional `topic` and
  `min_priority` filters, returns one page and whether there's more. A new client asks for the first page and the current cursor
  together, so it never fetches the whole history up front, and deltas carry on from that cursor.
- **S2** Devices: `PUT /v1/account/devices/{deviceId}` with `platform`, `push_token`, `name` and `muted_topic_ids`, and `DELETE`;
  revoking a session removes its device (with R9's socket close). Tokens rotate (`onNewToken`) through the same `PUT`.
- **S3** The FCM sender: on publish, every device of every account holding the topic, except where muted, gets the wake-up of
  decision 2 through the FCM HTTP v1 API, with the priority of decision 3. Behind an interface, faked in tests. A token FCM reports
  as gone is deleted. Settings `WHSP_FCM_CREDENTIALS` (the path to a service-account file, never in the repo) and
  `WHSP_FCM_PROJECT`; without them the server runs with no push, as a self-hosted one does.
- **S4** The web on S1: a ciphertext cache and the cursor in IndexedDB (no keys, so the "no keys at rest" rule holds), cleared on
  sign-out. Unlock decrypts only the newest page of the cache and fetches the delta; older pages come from the cache, then from
  S1b, as the reader scrolls. Search and tags follow decision 10.
- **Risk first:** FCM HTTP v1 needs an OAuth access token from a service-account JWT signed with RSA (RS256). Check that the crypto
  library signs RS256 on the server's platforms (macOS and Linux) before building S3; if it can't, decide between another library
  and a small signing step outside Kotlin/Native.

## Phase A: the Android app

- **A1** `mobile/`: Compose Multiplatform, a shared module (UI, state, the cache) and `androidApp`; iOS targets declared only
  (decision 7). `core` gains an Android target and passes `protocol/test-vectors.json` there too. The repo's checks run the
  Android unit tests and lint; the quality bar is the same (detekt, ktlint, warnings as errors, sentence-named tests, no mocks).
- **A2** Sign-in: email and password, the KDF on the phone with progress (PBKDF2 at 600,000 rounds can take seconds on a slow
  phone), the Keystore-wrapped session (decision 4), lock and sign-out, the web links for sign-up and recovery.
- **A3** The cache and sync: SQLDelight for the ciphertext cache and cursor (it already runs the server and works on iOS), S1 on
  launch, on resume, on a push and on reconnect; the WebSocket while in the foreground with backoff. History fills in through S1b
  a page at a time (decision 10).
- **A4** Home: the message list (newest first, grouped by day, paged as decision 10 says, with a lazy list that decrypts a page as
  it comes into view), filters and search, unread, delete, pull to refresh, the teaching
  empty state, `click_url` and actions opened only for `http`/`https`.
- **A5** Send and topics: the send screen, topics with add, rename, mute (which also updates S2's `muted_topic_ids`), delete and the
  publish-key snippet.
- **A6** Push: FCM registration (S2), the wake-up handler running S1 and posting notifications by priority channel, the
  notification permission asked for after sign-in (Android 13 and later), a tap opening the message.
- **A7** Settings and About: notifications, sign out, About with name, version, build ID (the git commit and build number), the
  scrollable licences (whsp's licence plus a generated third-party list) and the greyed-out Change server, Coming soon.
- **A8** End to end on the emulator against a local `whsp-server`: sign in, see a message published with `whsp pub` arrive live,
  delete it on the web and see it vanish, filters, About. FCM itself can't run locally: S3 is tested with a fake sender, and one
  manual check with a development Firebase project proves the real path.

## Phase R: release on Google Play

- **R-A1** Signing (upload key outside the repo), Play App Signing, an internal-testing track.
- **R-A2** The Play data-safety form and a privacy policy page on whsp.dev that say exactly what decisions 2, 3 and 5 say.
- **R-A3** Versioning shared with the CLI release (`whsp --version` and the app's About agree on the scheme).

## What the owner provides

- A Firebase project for whsp (one for development, one for production is cleaner) and its Android app registration. The
  `google-services.json` and the server's service-account file are never pasted into a chat or committed; they're placed on disk
  and pointed at by the build and by `WHSP_FCM_CREDENTIALS`.
- The licence (PLAN.md W8): About shows it.
- A Google Play developer account, for phase R.

## Order

L1 → L2 → L3 (with L4 on the web) → S1 → S1b → S4 → the RS256 check → S2 → S3 → A1 → A2 → A3 → A4 → A5 → A6 → A7 → A8 → R. Phase L and
S1 can run side by side (different files); everything in phase A waits for L3 and S1.
