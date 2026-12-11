# Plan

What's next, in order. Each section has an ID for commits and handoffs to refer to. Remove an item when it's done, in the same
commit as the work; `git log` is the record of what's finished.

## v1: website, web app, server and CLI

Done so far: `core` crypto (sealed boxes, accounts, vault, recovery, pairing), `server` (SQLite, accounts, vault sync, recovery,
pairing, static serving, topics registered to accounts), the CLI (`login`, `logout`, `whoami`, `topics`, and `pub` and `sub`
by name or by one topic's key), lint and test tooling, the `web` scaffold and its WebCrypto port of the crypto (tested in Node,
Chromium and WebKit), `/app`'s accounts, recovery and topics, `/app/pair`, which approves `whsp login` (tested end to end
with the real CLI), the live inbox (typed live events with removals pushed by the server, one account socket, lifetimes of
1 h to 7 d), and the `/` landing with its live sealed-box demo.

### API: settle what clients read, before they're written

- [x] **E5** Delete an account: `DELETE /v1/account` (re-checking `auth_key`) and the web app's Account page. The site's
  `/delete-account` (the store listings' delete account URL) gives its steps; the phone app's own button is A7 in
  `docs/MOBILE.md`.

### Web

- [x] **W5** `/docs` (done 2026-12-10): Use the CLI, Run your own server and How your messages stay private, with an index,
  linked from the landing's header, footer, quick start and pricing, in all 14 locales: each page is a whole document per
  locale (`src/lib/content/<locale>/docs/`, found by `docsDocument`), and one missing shows the English with a notice.
- [ ] **W18** The docs' translations were written without a native speaker: have one read each locale's.
- [ ] **W11** A message of a topic the web's copy of the vault doesn't have means the vault changed (docs/PROTOCOL.md §3, Sync):
  fetch the vault again. Today the inbox keeps its ciphertext and shows it once the topic reaches the vault by a save or a
  reload.
- [ ] **W12** A vault topic unregistered on another device before this browser's cache existed is named as gone only when the
  inbox is filtered to it (`404 unknown_topic`): following the account, the server sends `topic_removed` only in a delta. A route
  listing the account's topic ids would let the app compare them with the vault's on unlock.
- [ ] **W13** Two tabs of one account each follow the socket and write the same IndexedDB cache. Writes are idempotent and floors
  only go down, but a tab with an older cursor can write it back over a newer one (the next load replays a little more). Untested:
  test it, or let one tab own the socket (a `BroadcastChannel` or Web Locks).
- [ ] **W14** A search keeps every match's plaintext for as long as it runs: one that matches nearly everything holds the whole
  history decrypted. Cap the matches it holds (release the oldest, as the list releases far pages) or stop at a limit and say so.
- [ ] **W10** The legal pages (`/privacy`, `/terms`, details in `web/src/lib/site/legal.ts`): the operator is named on request only
  (as on Wireway's pages); the owner confirms the country, whose law applies, and that `support@whsp.dev` receives mail; then a legal review
  before sign-up asks anyone to agree. Sign-up then says that creating an account accepts both, with links, on the web and in
  the app at once. They state facts from the code (storage, logs, backups, Cloudflare): a change to any of those updates the
  pages in the same commit, and the phone apps' push services go in before the apps ship: the server keeps each phone's push
  token, name and muted topic ids (docs/ARCHITECTURE.md, Security model 4), and Google sees when each wake-up goes to it.
- [ ] **W9** One component per look across the landing and the app: the app's header takes `Logo`, `TopicCard`'s send tabs
  `ui/tabs` (the same classes), and the landing's demo notifications `MessageCard`'s look. Settle the `$` prompt's colour:
  phosphor on the landing and the topics empty state, muted in `TopicCard`.

- [ ] **W16** Search engines (the sitemap, `robots.txt` and each page's head are done, `web/src/lib/site/pages.ts`): the app's
  `noindex` is set by its script, since `200.html` is one file for every page; `whsp-server` could send `X-Robots-Tag: noindex`
  with the fallback and `/human-check` instead. A link-preview image larger than the 180 px touch icon (1200 × 630 for
  `summary_large_image`) waits on someone drawing one. JSON-LD `SoftwareApplication` on the landing once the price and
  platforms are settled.

- [x] **W15** Multi-language infrastructure and all 14 languages (`en-GB`, `de`, `fr`, `es`, `pt-BR`, `it`, `nl`, `pl`, `tr`, `ru`, `uk`, `ja`, `ko`, `zh-Hans`) across the site, web app, Android and iPhone apps, and iOS push extension (`docs/LOCALISATION.md`, `docs/GLOSSARY.md`): locale-prefixed site URLs, `LanguageSwitcher` with `whsp.locale` persistence and `whsp-push` service worker hand-off, `negotiateLocale`, per-app language declarations (`locales_config.xml`, `CFBundleLocalizations`), CJK system font fallbacks and line breaking, parity tests (`i18n.test.ts`, `TranslationParityTest`), e2e checks, and full-resolution screenshots. Remaining before release: fluent human review (Phase 6).
- [ ] **W17** Translated legal documents (`/privacy`, `/terms`, `/delete-account` in `web/src/lib/content/<locale>/`), legally reviewed per shipped locale, with a "which language binds" line; until then non-English pages show `legal_english_only` above `<div lang="en-GB">`.

### Webhook topics: a second way in, sealed on arrival

Decided 2026-12-08; design in `design/webhooks.md` and `design/webhooks.html`. A topic receives messages one of two ways,
picked when it's made and fixed for its life: **Sealed** (as today, end-to-end) or **Webhook** (anything posts JSON or text
to a private URL; the server seals each message with the topic's public key as it arrives and stores only that). This
reverses Security model 11 and AGENTS.md's first rule for webhook topics only. In order, each item one commit or a few:

- [x] **H1** Docs and `core`, the wire's source of truth. `docs/ARCHITECTURE.md` (Security model 3, 4, 11, and a rule for
  webhook topics), `AGENTS.md` (the first rule becomes "for a sealed topic"), `docs/PROTOCOL.md`: §1 the two kinds; §2 the
  payload's `via` (`"webhook"`, set by the server); §3 `POST /v1/hook/{token}` and its body rules; §4 registering a topic
  with its kind (a webhook topic registers with its public key and the token its client made and saved in the vault first,
  with that vault's `vault_revision`) and `POST .../webhook-token`; errors
  (`bad_payload`, and a webhook topic refusing sealed envelopes); the rate limits table. `core`: `NotificationPayload.via`,
  `VaultTopic.kind` and `webhook_token` (unknown to older clients, which ignore them), and the strict body parser (the one documented JSON shape, found by type or by
  sniffing, or plain text; anything else `400 bad_payload` naming the field) with its cases in
  `protocol/webhook-cases.json`, so the bridge (B1) can share it. Vectors: a payload with `via`.
- [x] **H2** Server: migration 8 (the topic's kind, public key, `SHA-256(token)`; `MigrationTest`, the `SchemaTest` pin);
  registration with a kind; `POST /v1/hook/{token}` sealing with `core` through the same store path, so limits, TTL, the
  daily count, sync and push are unchanged; rotate; the sealed route refusing webhook topics. Logs carry no
  token, body or header. Tests in `testApplication` and the client's `withRelay`.
- [x] **H3** `client` and the CLI: `whsp topics add <name> --webhook`, the kind in `whsp topics`, `whsp topics url <name>
  [--rotate]`. A CLI release follows (AGENTS.md, Releasing the CLI).
- [x] **H4** Web: the two-card choice in the add form (one new component, the cards), `TopicCard`'s badge (lock or webhook
  icon) and its "sealed" / "webhook" word with the can't-switch title, the Webhook URL row with New URL, Send tabs for a
  webhook topic (curl, Home Assistant, Browser posting to the URL). Every word in `en-GB.json` and the 13 other locales;
  `design/LANGUAGE.md`'s inventory; e2e and a11y for the form and the card; a What's new item. The Browser tab shipped as the existing
  "Test from here", posting to the URL.
- [x] **H5** Mobile (Android and iOS): the sheet's choice, the topic list's icons and way, the topic page's Webhook URL with
  Send a test and New URL, the message page's line for `via` ("Came by webhook and sealed when it arrived."). Strings in all
  locales, Roborazzi screenshots recorded after the change, a What's new item. Shipped: `ChoiceCards` in the sheet (Webhook offered when `/v1/config` allows it), the lock or webhook
  badge and word on every topic, the URL concealed after `whsp_hook_` with copy, Send a test posting the documented JSON
  (`RelayClient.publishWebhook`) and New URL, the message page's line, the three errors, 14 locales and the screenshots.
- [ ] **H6** Site, legal and listings: the landing line and FAQ, the privacy policy's Webhook topics section and table
  (en-GB; other locales keep W17's English-only note), the terms checked for any end-to-end promise about every message,
  `README.md`, the Play data safety form and App Store privacy labels (the owner's, in the consoles). Done on the web: the
  landing's Two ways in section under the demo, which now says it shows a sealed topic (the site has no FAQ), the privacy section and table, the terms' §7 and the footer's promise, now for sealed
  topics, and Pricing's promise for every topic; `README.md`'s claims, likewise. The headline is now
  "Private alerts from everything you run." on the landing page and in `README.md`. Left: the store forms.
- [ ] **H7** Later, after H6: integrations, made obvious. Start from what ntfy supports (its integrations list and its
  pre-defined templates, such as GitHub, Grafana and Alertmanager) and support each one fully: a named template on the webhook
  URL (`?template=github`; the name is the only thing the URL carries) that maps the service's own JSON onto the strict shape,
  cases from real payloads in `protocol/webhook-cases.json`, and a per-service setup guide the topic card links to (a picker
  of services on its Send tabs). The webhook already takes ntfy's JSON and headers (design/webhooks.md, Payload, which has the
  research: about 50 services in six shapes), and `?template=` reads fixed JSON (GitHub, Grafana, Alertmanager, Servarr, diun,
  Netdata Cloud: docs/PROTOCOL.md §3, Templates), and a webhook topic's Service tab (the app's Connect a service) gives
  each one's URL and steps. What's left: setup guides for the tools where a person writes the body (Home
  Assistant's `rest_command`, Uptime Kuma's custom body, Proxmox, Grafana 12, Alertmanager 0.32, Apprise
  `jsons://…?:message=body`, Shoutrrr `generic://…?template=json&messagekey=body`) and a page under `/docs` for each template's service (the steps its Service tab and the app's Connect a service give,
  design/webhook-templates.html), linked from the site. Netdata's test payload is undocumented: check the fallback shows its token on a real one.

### Forced updates: a minimum version per platform

Decided 2026-12-08; design in `design/force-update.md` and `design/force-update.html`. Each client sends
`Whsp-Client: <platform>/<version>`; a server with a minimum for that platform (`WHSP_MIN_ANDROID_VERSION`,
`WHSP_MIN_IOS_VERSION`, `WHSP_MIN_CLI_VERSION`, `WHSP_MIN_BRIDGE_VERSION`, unset by default) refuses it with
`426 update_required` on every `/v1` route but the config and the webhook, key routes included, and the client shows
Update whsp instead of half-working. F1–F5 ship in the same
release as webhook topics, which sets no minimum; F6 follows once that release is fully live everywhere.

- [x] **F1** Docs and server. `docs/PROTOCOL.md`: §3 the header, which routes are checked (every `/v1` route and both
  sockets, key routes included) and which never are (health, `.well-known`, `/v1/config`, the hook); a request without the
  header refused only on session routes, once the Android, iOS and CLI minimums are all set; `/v1/config`'s `min_versions`, the socket's `1008 update_required`; §4's newer vault, refused with a request to
  update instead of read only; Errors, `426 update_required` with
  `platform` and `min_version`; §6 the three settings. Server: the settings in `ServerConfig.fromEnvironment` (a bad version
  stops startup), one check before routing, the header in CORS's allowed headers, logs naming platform and version. Tests in `testApplication`; `deploy/whsp.env.example`.
- [x] **F2** `client` and the CLI. The header from `configureWhsp`, with the platform and version passed in by each caller
  (macOS's CLI and the iPhone app share the Apple engine); `update_required` as its own exception carrying `min_version`;
  `min_versions` in the config model. The CLI's one line with the upgrade command found from how it was installed
  (Homebrew prefix, pacman's and dpkg's databases, `/etc/os-release`), and a newer vault saying the same. Tests with
  `withRelay`, including the header on WebSocket handshakes. New vault versions and other new formats written only once
  `/v1/config`'s Android, iOS and CLI minimums are all set and at least the version that reads them. `whsp bridge` sends `bridge/<version>`, checks `/v1/config` at start, keeps running when outdated (a log line
  at start and hourly naming the image to pull) and passes `426 update_required` to its callers; docs/BRIDGE.md's Answers
  and Running it. A CLI release follows with the webhook release.
- [x] **F3** Mobile (Android and iOS). The Update whsp screen at the root (shipped components only), opened by `/v1/config`
  at launch and on resume, by any `update_required`, and by a newer vault; Google Play (for the GitHub APK too:
  it's Play's own) or the App Store under the app's own id, `whsp.dev/update` under any other. No Play in-app update library: the GitHub APK must work without Play services. The push path's one replaced "Update whsp to read new messages."
  notification (Android after a refused sync; the iOS extension from an "update required" mark the app keeps in a
  keychain item the two share, since it opens pushes without the server). A debug-only setting to claim an older version, for trying it
  against a local server. The read-only mode goes: a newer vault opens the Update screen, and its
  strings and `editable` state are removed. Strings in all 14 locales, Roborazzi screenshots recorded after the change.
- [x] **F4** Web. The header (`web/<version>`); SvelteKit's version check with the inbox's Reload `Notice`; a reload on a
  newer vault or `update_required` in place of the read-only mode; the site's `/update` page (each platform's way to
  update) in all 14 locales, with its a11y entry. `npm run check`; e2e for the notice and the page.
- [x] **F5** The release checklists, each a step done by hand: AGENTS.md's Releasing the CLI (step 7, after the checks),
  docs/MOBILE.md Phase R and docs/IOS.md's App Store review (24 h after 100 % or released, the OS floor unchanged, only
  when the release needs it, a version that platform shipped, the CLI's glibc and macOS floors unchanged), and docs/BRIDGE.md's In Docker for the bridge (once its image is pushed under the version's tag). `README.md`'s running section names the settings.
- [ ] **F6** Set a minimum the first time a release needs one (F5's checklists); none is needed for the webhook release, since
  there are no users on older versions.
- [ ] **F7** A server too old for the client, built with the first release that needs something new from the server. That
  release bumps `/v1/config`'s protocol `version`; the apps, the CLI and the web read it at launch, as they read
  `min_versions`, and a server under the one they need gets one plain screen or line: "This server runs an older whsp. Ask
  its owner to update it." No server version label in Settings. whsp.dev is always deployed before the apps, so only
  self-hosted servers can hit this.

### Bridge: posting to a sealed topic from services that can't seal

The end-to-end way to do what a webhook topic does: a bridge the person runs seals with the topic's publish key and posts to
the existing `POST /v1/topics/{topicId}`, so nothing it sends is ever readable on the server. With webhook topics (above)
it's for people who want that guarantee; B2 and B3 shrink accordingly once H4 ships.

- [ ] **B1** The rest of `whsp bridge` (docs/BRIDGE.md; the command and its image are in): run the image on a NAS next to the apps
  it's for and send from each (Uptime Kuma, Grafana, Home Assistant, Proxmox), checking they take a publish key where they want
  an ntfy topic, which is longer than ntfy's 64 characters; then push the image for both architectures once its
  registry is settled. The image ran on linux/arm64 under Colima, sealing to whsp.dev over TLS; linux/amd64 hasn't run.
- [ ] **B2** The bridge as the person's own Cloudflare Worker, for services that need a public HTTPS URL (GitHub, Stripe): the
  same input and the same key-in-the-path URL, sealed with `web/src/lib/crypto` (WebCrypto runs in Workers), deployed with a
  Deploy to Cloudflare button from its own folder. It takes the same templates as webhook topics (H7, shared through
  `core`), and so does B1.
- [ ] **B3** Say it where people look: a Publishing section in `/docs` (W5) covering `whsp pub`, the bridge, the Worker, and the
  raw route with short seal-it-yourself examples (JS, Python, Go) checked against `protocol/test-vectors.json`, and webhook
  topics; on a sealed topic's `TopicCard`, a Bridge tab beside Terminal and Browser, with the Docker line and the deploy
  button, the key filled in.

### Limits: free and paid accounts on whsp.dev

The caps are a server's settings (`WHSP_MAX_TOPICS`, `WHSP_MAX_DEVICES`, `WHSP_DAILY_MESSAGES`, `WHSP_MAX_TTL`; docs/PROTOCOL.md
§6): unset, a self-hosted server allows `100` topics and `20` devices, no daily cap and 7 d, and a longer lifetime is shortened
to the cap rather than refused. whsp.dev sets the Free column. What costs the server is messages times how long they
are kept, so the daily cap and the lifetime are what protect it; the topic and device caps stop abuse and give a reason to pay.
The target, decided 2026-12-06:

| | Free | Paid |
| :--- | :--- | :--- |
| Topics | `5` | `100` |
| Messages a day, per account | `250` | `5,000` |
| Message lifetime | up to 24 h, 24 h by default | up to 7 d, 3 d by default |
| Devices getting notifications | `3` | `20` |
| Message size | `64 KB` | `64 KB` |

- [ ] **L3** Say the limits where people meet them. In: the landing's Pricing section (numbers in `web/src/lib/site/plans.ts`,
  which the server's settings must match), the privacy policy and the terms, each refusal in the web app, the CLI and the phone
  app, and the web send form's lifetimes, which stop at the server's `max_ttl_seconds`. Still to do: the web app showing what's
  left before a cap is hit (topics `{count}` of `{max}` is in, and the account page shows today's messages of the daily cap;
  the send form doesn't yet).
  whsp.dev's own settings are on the host: `deploy/whsp.env.example` lists them.
- [x] **L4** Pro, €3 a month or €30 a year, sold on the web through Stripe (done 2026-12-10; `docs/payments.md`, PROTOCOL §6
  Plans). Two payment links with Managed Payments (Stripe is the merchant of record; cancelling at link.com), opened from the
  web app's account page with `client_reference_id` and the email prefilled. The server learns of payments only from the signed
  webhook (no API key); Pro lasts to the period's end plus 3 days' grace while the subscription is live. When Pro lapses nothing
  is deleted: the five oldest topics keep working and the rest are paused (`403 topic_disabled`), greyed out in the web app and
  the phone app. The apps sell nothing and name no price. Devices follow the usual cap: adding refused at or over it, nobody
  signed out. The CLI says why a topic is paused and marks paused topics in `whsp topics`.
  Pro only raises whsp.dev's limits: choosing your own server in the apps (M4) is free for everyone, never a Pro feature.
- [x] **L7** The admin page, `/app/admin` (done 2026-12-10), for `WHSP_ADMIN_EMAIL`'s account only (the server answers anyone
  else `404`): each account's email, plan and interval, due date, last active, topics, devices and messages over 24 hours, 7 and
  30 days (hourly counts, never content), totals for every account, and payments no account matched.
- [ ] **L8** Later: tell people before Pro runs out and once it has, so they know why a topic stopped (a whsp notification,
  an email, or both).
- [x] **L5** A device list (done 2026-12-08). The web app's account page and the app's Settings list the account's devices
  and browsers getting notifications (`GET /v1/account/devices`), each name sealed with `vault_data_key` so only the account's
  devices read it; removing another one signs it out, and when the account is full both offer to replace the device inactive
  the longest. The cap is the server's (`WHSP_MAX_DEVICES`, `none` for no cap, shown as ∞). Design: `design/devices.html`.
- [x] **L6** The CLI's name stays off the server (done 2026-12-11): `whsp login` puts it in the pairing URL's fragment beside its
  key, the approval page shows it from there, and the server keeps no name on a pairing or a session (migration 10 erased them).

### Release readiness

- [ ] **R11** `whsp sub` refused for its version sometimes first says it "can't reach" the server ("the connection closed without
  saying why; retrying in 1 s") and only then that it's too old: the refused socket's close reason is lost now and then, so
  `UpdateEndToEndTest`'s `a whsp under the server's minimum says how to update it` fails about one run in three. Find which side
  drops it (the server's close on a refused handshake, or how the CLI reads it) and fix that, not the test.
- [ ] **R10** The CLI's tests on Fedora: its SQLite can't open the in-process server's named in-memory database
  (`SQLITE_CANTOPEN`), so 39 of them fail there; on Debian all pass. Only the tests: the CLI itself doesn't link SQLite.
- [x] **R7** Homebrew: tap `whsp-dev/homebrew-whsp` (public), formula `whsp`, the CLI only (`whsp-server` isn't packaged
  anywhere: self-hosters build it), for Apple silicon and Linux (x64, arm64), from whsp's GitHub releases. The macOS binary is
  signed with the Developer ID and notarised (`scripts/dist.sh`). A desktop app, if there is one, is the cask `whsp-app`.

## Later

- **M1** Mobile (v1.1): Compose Multiplatform + `compose-unstyled`, iOS Notification Service Extension linking `core`.
  `docs/IOS.md` has the research and the phases. The iPhone app is built up to its release (I0 to I4, and I5's repository
  work): left are a check of push on a real phone with a signed build, and the owner's release steps (`docs/IOS.md` §4, I5).
- **M2** Push wake-ups through APNs and FCM carrying only ciphertext.
- **C1** `whsp sub` with no topic on the one account socket (`WS /v1/account/ws`) rather than a socket per topic. That socket closes
  with `1008 invalid_token` when the CLI's session is revoked: `whsp sub` says it was signed out and stops instead of reconnecting.
- **C2** Desktop notifications from the CLI: `whsp sub --notify` shows each new message as a system notification (title, body,
  topic name), decrypted on the machine as now, so no push service sees anything. macOS through `osascript`, Linux through
  `notify-send`; the text goes in as arguments, never spliced into a script or a shell line. Stored messages it replays on start
  don't notify. Only while `sub` runs: a launchd or systemd user service example in the README keeps it running after login.
- **N1** Web push: done for desktop browsers and Android (notifications while closed, content opt-in). Still to do: a web app
  manifest so an iPhone or iPad can add whsp to its Home Screen and get them too; then key rotation for a topic and a `⌘K`
  command menu in the web app.
- **M3** QR codes for the phone: scan to sign it in (the `/app/pair` approval), or to take one topic's secret key, for someone
  else's phone that should get only that topic.
- **M4** The mobile apps take any server, `whsp.dev` by default, as the CLI does, free for every account (decided 2026-12-10:
  never Pro-only). Only the published apps hold the APNs and FCM
  keys, so a self-hosted server wakes a phone through a push relay on `whsp.dev` that carries only ciphertext, the way ntfy's
  `upstream-base-url` does; the relay decides who may use it (free and rate-limited at personal scale). Without it a self-hosted
  phone gets messages only while the app is open (iOS) or through a connection it holds open (Android).
- **S5** A ready-made `whsp-server` to download (release archives for Linux x64 and arm64, with the web app), so self-hosting
  doesn't need a Mac to build on; `/docs/self-hosting` then installs from it instead of `deploy/push.sh`.
- **M5** Localised store listings (`mobile/store/listing.md`) and localised store screenshots from `StoreScreenshotTest` for Google Play and the App Store before shipping non-English store releases.
- **U1** The app's swipe deletes a message at 40% of the row, without asking: easy to hit while scrolling. A higher threshold, or
  one that wants a deliberate fling.
- **U2** Change the password while signed in, with the current one, on the web's account page and in the app's settings: today
  only recovery changes it, which spends the recovery key's flow on someone who knows their password.
- **U3** In the app, a card that says why before the system's notification prompt, as the web's banner does, rather than asking
  on the inbox's first open (iOS asks only once). Changes the rule in `docs/MOBILE.md` (A6).
- **U4** A message's link and action buttons open through the system, so a universal link reaches its app (Home Assistant,
  GitHub) instead of an in-app browser; whsp's own pages keep the Custom Tab / `SFSafariViewController`.
- **U5** Polish from the UX review: the web inbox's **Add a topic** as a button and the push banner after it; the web topic card
  with the publish key before the topic id, folded when there are several; tags and a link in the web's send form; day headers
  in the web inbox; **Mark all read** in the app; save (not only copy) for the recovery key in the app, as `docs/MOBILE.md`
  says; a menu for the site's sections on phones; **Get started**'s phone and Windows tabs say to make a topic and send a test;
  **Lock** beside **Sign out** in the web app, and a warning that signing out turns off this browser's notifications.
- **P1** Passkeys with the WebAuthn PRF extension (`docs/PASSKEYS.md`): sign in and open the vault with a fingerprint, face or
  passkey, no password typed. The PRF output wraps the same `vault_data_key` as a third wrap beside the password's and the
  recovery key's, so the server still holds nothing that opens a vault, and a lost or flaky passkey costs a password prompt, never
  data. Web and server first (WebAuthn verified by hand on Kotlin/Native, a migration, the routes and `docs/PROTOCOL.md`, vectors
  for the wrap); recovery deletes every passkey and adding one asks for the password again. The phone app follows after a spike
  showing Credential Manager passes PRF through with the same output as the browser. The doc's open questions need the owner's
  answers first.
