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

- [ ] **E3** API examples in `protocol/api-examples/`, written from what the server really sends (`WHSP_UPDATE_EXAMPLES=1`) and read
  by the web app's type tests.
- [x] **E5** Delete an account: `DELETE /v1/account` (re-checking `auth_key`) and the web app's Account page. The site's
  `/delete-account` (the store listings' delete account URL) gives its steps; the phone app's own button is A7 in
  `docs/MOBILE.md`.

### Web

- [ ] **W5** `/docs`: running the CLI and a relay, the security model in plain words, linked from the landing.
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
- [ ] **W8** The landing's headline, the last open decision (`design/landing/IDEAS.md`). Settled: the licence (PolyForm Strict,
  `LICENSE`; the site says source-available, never open source) and the repository (`github.com/whsp-dev/whsp`, private until
  launch: its links 404 for visitors until then).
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
  `summary_large_image`) waits on the landing's branding (W8). JSON-LD `SoftwareApplication` on the landing once the price and
  platforms are settled.

- [x] **W15** Multi-language infrastructure and all 14 languages (`en-GB`, `de`, `fr`, `es`, `pt-BR`, `it`, `nl`, `pl`, `tr`, `ru`, `uk`, `ja`, `ko`, `zh-Hans`) across the site, web app, Android and iPhone apps, and iOS push extension (`docs/LOCALISATION.md`, `docs/GLOSSARY.md`): locale-prefixed site URLs, `LanguageSwitcher` with `whsp.locale` persistence and `whsp-push` service worker hand-off, `negotiateLocale`, per-app language declarations (`locales_config.xml`, `CFBundleLocalizations`), CJK system font fallbacks and line breaking, parity tests (`i18n.test.ts`, `TranslationParityTest`), e2e checks, and full-resolution screenshots. Remaining before release: fluent human review (Phase 6).
- [ ] **W17** Translated legal documents (`/privacy`, `/terms`, `/delete-account` in `web/src/lib/content/<locale>/`), legally reviewed per shipped locale, with a "which language binds" line; until then non-English pages show `legal_english_only` above `<div lang="en-GB">`.

### Webhooks: publishing from services that can't seal

Anything that only calls a URL (Home Assistant, Uptime Kuma, Grafana, Proxmox, GitHub, Stripe) can't seal a message, and the
relay never takes plain text (docs/ARCHITECTURE.md, Security model 11). So it reaches whsp through a bridge the person runs: it
seals with the topic's publish key and posts to the existing `POST /v1/topics/{topicId}`, so the relay and its wire don't change.

- [ ] **B1** The rest of `whsp bridge` (docs/BRIDGE.md; the command and its image are in): run the image on a NAS next to the apps
  it's for and send from each (Uptime Kuma, Grafana, Home Assistant, Proxmox), checking they take a publish key where they want
  an ntfy topic, which is longer than ntfy's 64 characters; then push the image for both architectures once the repository and
  its registry are settled (W8). The image ran on linux/arm64 under Colima, sealing to whsp.dev over TLS; linux/amd64 hasn't run.
- [ ] **B2** The bridge as the person's own Cloudflare Worker, for services that need a public HTTPS URL (GitHub, Stripe): the
  same input and the same key-in-the-path URL, sealed with `web/src/lib/crypto` (WebCrypto runs in Workers), deployed with a
  Deploy to Cloudflare button from its own folder. Templates turn a service's JSON into a title and body
  (`?template=github|grafana|alertmanager`, as ntfy names them); B1 takes them too, with their cases in
  `protocol/bridge-cases.json`.
- [ ] **B3** Say it where people look: a Publishing section in `/docs` (W5) covering `whsp pub`, the bridge, the Worker, and the
  raw route with short seal-it-yourself examples (JS, Python, Go) checked against `protocol/test-vectors.json`; a Webhook tab on
  `TopicCard` beside Terminal and Test, with the Docker line and the deploy button, the key filled in.

### Limits: free and paid accounts on whsp.dev

The caps are a server's settings (`WHSP_MAX_TOPICS`, `WHSP_MAX_DEVICES`, `WHSP_DAILY_MESSAGES`, `WHSP_MAX_TTL`; docs/PROTOCOL.md
§6): unset, a self-hosted server allows `100` topics and `20` devices, no daily cap and 7 d, and a longer lifetime is shortened
to the cap rather than refused. whsp.dev sets the Free column. What costs the server is messages times how long they
are kept, so the daily cap and the lifetime are what protect it; the topic and device caps stop abuse and give a reason to pay.
The target, decided 2026-12-06:

| | Free | Paid |
| :--- | :--- | :--- |
| Topics | `5` | `100` |
| Messages a day, per account | `250` | `10,000` |
| Message lifetime | up to 24 h, 24 h by default | up to 7 d, 3 d by default |
| Devices getting notifications | `3` | `20` |
| Message size | `64 KB` | `64 KB` |

- [ ] **L3** Say the limits where people meet them. In: the landing's Pricing section (numbers in `web/src/lib/site/plans.ts`,
  which the server's settings must match), the privacy policy and the terms, each refusal in the web app, the CLI and the phone
  app, and the web send form's lifetimes, which stop at the server's `max_ttl_seconds`. Still to do: the web app showing what's
  left before a cap is hit (topics `{count}` of `{max}` is in; the day's messages aren't, as the server doesn't report them yet).
  whsp.dev's own settings are on the host: `deploy/whsp.env.example` lists them.
- [ ] **L4** The paid plan, Pro at €3 a month (a yearly price is open), billing through a payment
  provider that the server never hands card details to, and a plan per account the limits read. Its own design first: what
  happens to messages and topics over the free caps when a plan lapses, refunds, and what the privacy policy then adds.
- [ ] **L5** A device list, in a later release (decided 2026-12-06: the caps went live without it). The web app's account page
  and the app's settings list the account's devices and browsers getting notifications, and removing one frees its place. Design:
  `design/devices.html` (mobile, tablet, web). Decided 2026-12-08:
  - **Wire** (`docs/PROTOCOL.md`): a new `GET /v1/account/devices` gives each device's id, platform, `sealed_name`,
    `created_at_ms` and `registered_at_ms` (no push token or keys), and the account's own `max_device_count`.
  - **Sealed names:** a device's name is sealed with `vault_data_key` (AES-256-GCM, AAD bound to the device id, test vectors in
    `protocol/test-vectors.json`) before it leaves the device; a plaintext name is never stored, and a migration erases the
    stored ones. The server never reads a device's name. The web names a browser "Chrome on macOS", not "Chrome". The CLI's
    pairing still sends its name in the clear (`device_pairing.device_name`, for the approval page): seal or drop it too.
  - **The limit is the server's:** the clients show whatever `max_device_count` it gives and never put in their own; one it
    leaves out, or `null`, shows as ∞ ("5 of ∞", never full; today's fallback to `20` in both clients goes, and both learn to
    read `null`). `WHSP_MAX_DEVICES=none` gives `null`; unset stays `20`, a number stays `1` to `100` (`docs/PROTOCOL.md` §6,
    `deploy/whsp.env.example`). Per account, so L4's plans need no client change. The copy names no server or plan.
  - **Removing signs it out:** `DELETE` of another device of the account also ends the session it's tied to, so it can't
    register itself back the next time it's unlocked.
  - **No room:** `device_limit` in the app and the web opens the list instead of only refusing, the device inactive the longest
    first with one tap to replace it. Never automatic: a device is signed out only when the person picks it.
  - **The app's inbox:** while this device isn't registered it reads the list; when the account is full its notifications card
    says so and opens Devices (this device left out, the suggestion first) before the system asks for permission, and it
    replaces the amber warning a `device_limit` shows today.
  - **Words:** device (any install of the app) versus browser, never phone; "active", not "opened", for `registered_at_ms`.

  Until then a place frees itself on signing out there, an uninstall or cleared browser data (the push service says the address
  is gone), and the `device_limit` error says to sign out there; a lost device that never signed out holds its place until the
  recovery key ends every session.

### Release readiness

- [ ] **R1** Run the Linux CLI (`scripts/linux-libs.sh` fetches Debian's SQLite); a smoke test on a Linux host, `whsp sub`
  included (the curl engine's WebSockets have never run). `whsp-server` for linuxArm64 runs on Debian 13 behind a tunnel
  (`deploy/`); its Turnstile check, which also goes through the curl engine, has passed there. The linuxArm64 CLI has run in the
  bridge's image (Debian 13): `whsp bridge` sealed and published to whsp.dev over curl's TLS. The CLI's whole test suite (`login`,
  `sub` over WebSockets, `pub`, against the real server in process) passes on Debian 13 for linuxX64 and linuxArm64 (containers
  on a Mac, run from `cli/`: `cli/build/bin/<target>/debugTest/test.kexe`, with `libsqlite3-0`). Not yet: `sub` and `login`
  against whsp.dev over TLS on a Linux host.
- [x] **R7** Homebrew: tap `whsp-dev/homebrew-whsp` (public), formula `whsp`, the CLI only (`whsp-server` isn't packaged
  anywhere: self-hosters build it), for Apple silicon and Linux (x64, arm64), from whsp's GitHub releases. The macOS binary is
  signed with the Developer ID and notarised (`scripts/dist.sh`). A desktop app, if there is one, is the cask `whsp-app`.
- [ ] **R8** Linux packages of the CLI, after R1, from the `whsp-dev/packages` repo: `scripts/dist.sh` also makes
  `whsp-<version>-linux-x64.tar.gz` and `linux-arm64` (the same layout, `bin/whsp`, `LICENSE` and `THIRD-PARTY-LICENCES.txt` from
  `:cli:thirdPartyLicencesLinuxX64`; packages install it in `/usr/share/doc/whsp/`, the AUR's in `/usr/share/licenses/whsp/`).
  Then the AUR's `whsp-bin` (drafted), the AUR's `whsp` built from source (x86_64 only), and apt (Debian, Ubuntu) and dnf
  (Fedora) repos at `pkg.whsp.dev`.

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
  manifest so an iPhone or iPad can add whsp to its Home Screen and get them too, and a list of this account's phones and browsers
  on the account page (L5); then key rotation for a topic and a `⌘K` command menu in the web app.
- **M3** QR codes for the phone: scan to sign it in (the `/app/pair` approval), or to take one topic's secret key, for someone
  else's phone that should get only that topic.
- **M4** The mobile apps take any server, `whsp.dev` by default, as the CLI does. Only the published apps hold the APNs and FCM
  keys, so a self-hosted server wakes a phone through a push relay on `whsp.dev` that carries only ciphertext, the way ntfy's
  `upstream-base-url` does; the relay decides who may use it (free and rate-limited at personal scale). Without it a self-hosted
  phone gets messages only while the app is open (iOS) or through a connection it holds open (Android).
- **M5** Localised store listings (`mobile/store/listing.md`) and localised store screenshots from `StoreScreenshotTest` for Google Play and the App Store before shipping non-English store releases.
- **U1** Undo a message delete, web and app: the message leaves the list at once and the `DELETE` goes out after about five
  seconds unless **Undo** is pressed (a snackbar). The app's swipe deletes at 40% of the row, easy to hit while scrolling.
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
