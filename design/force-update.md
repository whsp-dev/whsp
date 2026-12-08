# Forced updates: a minimum version per platform

Mockups: `force-update.html` (same folder). Decided 2026-12-08 (PLAN.md, Forced updates): the owner took every
recommendation below, with the key routes and the bridge checked and versioned like the CLI. It ships in the same release
as webhook topics.

## Why

Every format change today carries a workaround for the clients that came before it: the vault's read-only "newer vault"
mode, and an app older than webhook topics showing them as sealed and failing to publish to them. With a minimum version
per platform, the server tells a client that is too old to update, and the client says so plainly instead of half-working.
Old clients stop being a reason to keep code.

It's a convenience, not a security boundary: a client can claim any version. Nothing about what the server may see changes.

## Behaviour

- **Each platform has its own minimum:** Android, iOS, the CLI and the bridge. Android and iOS ship at different times
  (Play's review and rollout, App Store review), and the bridge's image is pushed on its own (B1), so each minimum goes up on
  its own, by hand, once that platform's version is fully live (Release steps, below). The web has no minimum: the server
  serves the current web.
- **A client too old for the server stops and says what to do.** The apps show one full-screen Update whsp screen with
  the store's button; the CLI prints one line naming the upgrade command for how it was installed; the bridge passes the refusal to the app that called it and logs how to update its image. Nothing half-works
  behind it: an outdated app shows no inbox, no topics and no keys until it's updated.
- **Nothing is lost.** Updating keeps the account, the topics and the keys on the device. Messages sent meanwhile wait on
  the server for their lifetime, as they do for a phone that's off, and arrive after the update.
- **Notifications keep coming, as one prompt.** The server keeps pushing to an outdated phone (it doesn't know a device's
  version, and the push is what brings the person back). An outdated app shows one notification in place of the
  messages, replaced rather than stacked: "Update whsp to read new messages." Tapping it opens the Update screen. (How each
  phone learns it's outdated differs: Push, below.)
- **Key routes are checked too.** Publishing, reading and following a topic by its keys (`whsp pub --pub`, `whsp sub
  --sec`, the bridge) are checked like everything else, so a payload or envelope change can retire old senders as well.
  What can't send the header isn't: a webhook URL's callers, and the seal-it-yourself scripts of B3 (Wire, below). A CLI
  or bridge minimum therefore stops unattended senders (a cron job's `whsp pub`), which is one more reason a minimum goes
  up only when a release needs it.
- **A self-hosted server sets no minimum** unless its owner wants one: unset, nothing is ever refused for its version.
- **New formats wait for the minimums.** A client writes a new vault `version` (or anything else older clients can't
  read) only once `/v1/config`'s Android, iOS and CLI minimums are all set and at least the first version that reads it.
  Otherwise the Android release that writes it, live while the iPhone's is still in review, would put every iPhone on an
  Update screen with no update to install. On a server where any of them is unset (a self-hosted one, unless its owner
  sets them), the old format is kept: setting the minimums is what turns new formats on, and the release notes say so.
- **A newer vault means "update", not "read only".** With that rule, a client that opens a vault whose `version` it doesn't
  know is outdated and its store has the update, so it shows the same Update screen (the CLI the same line) instead of
  today's read-only mode, and the web reloads itself. That retires the read-only mode on every client (Retiring, below).

## Wire

PROTOCOL.md becomes the source of truth once F1 lands; until then this section is.

- **The header:** every first-party client sends `Whsp-Client: <platform>/<version>` on every request and on the
  WebSocket handshakes: `android/1.3.0`, `ios/1.3.0`, `cli/1.3.0`, `bridge/1.3.0`, `web/1.3.0`. The version is `whsp.version`
  (`major.minor.patch`, docs/MOBILE.md R-A3), the one About and `whsp --version` show. The iOS notification extension sends
  `ios/` with the app's version. `whsp bridge` is the CLI's binary but its own platform: it ships as an image, on its own
  schedule, and runs unattended, so raising the CLI's minimum mustn't stop a bridge whose new image isn't out yet. A later
  first-party sender (B2's Worker) gets a platform of its own the same way. No `X-` prefix (RFC 6648); not `User-Agent`, which browsers won't let a page set and which
  engines fill with their own words. `WHSP_CORS_ORIGINS` adds it to the allowed headers. A header the server can't read is
  treated as absent, never refused.
- **What's checked, for a request with the header:** every `/v1` route and both sockets, including the key routes
  (`POST /v1/topics/{topicId}`, `GET .../messages`, `WS /v1/topics/{topicId}/ws`) and the routes that make a session
  (`/v1/auth/*`, sign-up, recovery, pairing), so an outdated app is told before anyone types a password.
- **Never checked:** `GET /health`, `/.well-known/*`, `GET /v1/config` (an outdated client must still read why),
  `POST /v1/hook/{token}` (its callers are other people's apps) and the web's files.
- **The refusal:** `426 update_required`, `{"error": "update_required", "message": "...", "platform": "android",
  "min_version": "1.3.0"}`. `message` names the version and `https://whsp.dev/update` (below), because it's what clients
  from before this release print. The account socket is accepted and closed at once with `1008` and `update_required` as
  the reason, as a refused topic is today. RFC 9110 asks a 426 to carry `Upgrade`; there's no protocol to switch to, so
  the server sends none and clients go by `error`. 426 rather than 403 so an access log or Cloudflare's analytics, which
  see only the status, count the outdated clients.
- **No header** is a client from before this release, or someone's own code sealing with a key. On the routes that need
  a session (Bearer, the account socket) it's refused once the Android, iOS and CLI minimums are all set, with the lowest
  of them as `min_version` and no `platform`: only whsp's own clients ever hold a session, and the server can't tell an old
  Android app from an old iPhone app or CLI without guessing from engine user agents, where a wrong guess cuts off the
  platform whose update is still in review. On the key routes it's never refused: an old `whsp pub --pub` there can't be
  told from a script, and stopping the scripts would break B3's examples. All get raised together after the webhook
  release anyway (F6). No bridge image was ever published, so there's no header-less bridge to stop.
- **`GET /v1/config`** gains `"min_versions": {"android": "1.3.0" | null, "ios": ..., "cli": ..., "bridge": ...}`, so an app checks at
  launch, before signing in, and never needs a refusal to find out.
- **Settings:** `WHSP_MIN_ANDROID_VERSION`, `WHSP_MIN_IOS_VERSION`, `WHSP_MIN_CLI_VERSION`, `WHSP_MIN_BRIDGE_VERSION`, each `major.minor.patch`, read once
  in `ServerConfig.fromEnvironment`. Unset (the default): no minimum. One that isn't a version stops the server at startup.
  Raising one is an edit of whsp.dev's environment file and a restart (`deploy/whsp.env.example` lists them).
- **Comparison** is numeric, part by part (`1.10.0` > `1.9.3`). No pre-release suffixes: whsp doesn't ship any.
- **Errors table:** `426 update_required`, "a client under this server's minimum for its platform (§6); `min_version` names
  it". `ApiConventionsTest` checks the literal.
- **Logs** carry the platform and version, never the rest of the request (they say which clients are left before a
  minimum goes up).

## Each client

All of it follows `design/LANGUAGE.md` and reuses shipped components: no new look.

### Android and iOS: the Update whsp screen

One screen on both, at the root in place of everything else, with no back. It opens when `/v1/config`'s minimum is above
the app's version (at launch and each time the app comes to the front), on any `update_required` refusal or socket close,
and on a vault newer than the app knows.

- `PageHeading` "Update whsp" (the screen's one `h1`), then a `sentence`: "This version of whsp is too old for whsp.dev.
  Update to 1.3.0 or later to read your messages and change your topics." (the server's host, the minimum).
- A meta line in `caption`: "this app 1.2.1 · needs 1.3.0".
- The one primary button, full width: **Update in Google Play** (`market://details?id=dev.whsp.app`, falling back to the
  https listing) or **Update in the App Store** (`itms-apps://apps.apple.com/app/id6843646378`). An Android app not
  installed by Play (the APK from GitHub releases; the installer from `getInstallSourceInfo`) gets **Download the update**,
  opening `https://whsp.dev/update`.
- A `Footnote` (the lock): "Updating keeps your account, topics and keys. Messages sent meanwhile wait on the server until
  they expire."
- Opened for a newer vault, with no minimum from the server, the sentence says "Your topics were saved by a newer whsp.
  Update to read and change them." and there's no meta line.

**Android: the screen, never Play's in-app update API.** Play Core's immediate update is one tap shorter, but the APK on
GitHub releases must keep working without Play, so the app takes no Play update library. The listing's own Update button is
one tap away, and the screen is the iPhone's too.

**Push.** The two phones learn it differently (docs/PROTOCOL.md §4, Push):

- **Android:** FCM only says `sync`; the app syncs with the session, is refused with `update_required`, and posts the one
  "Update whsp to read new messages." notification (one id, replaced each time).
- **iPhone:** the sealed message comes inside the push and the extension opens it on the phone, usually without asking the
  server, so a refusal can't tell it. The app keeps "update required, minimum 1.4.0" where the extension reads it: a
  keychain item the two share, like the kept session the extension already reads (docs/IOS.md §2.2), written whenever it sees `/v1/config` or `update_required`, and
  cleared once it's current. With that mark, the extension shows the update notice in place of the message; without it
  (the app not opened since the minimum went up), it shows the message as today, which is harmless: payloads only gain
  optional fields (PROTOCOL.md §2). Its own fetches (a long message, a topic it doesn't know) set the mark on a refusal.
  The extension has its own strings, in all 14 locales like the rest.

### CLI

On `update_required` it prints one line to stderr and exits `1`, as every refusal does:

```
whsp: this whsp (1.2.1) is too old for https://whsp.dev, which needs 1.3.0 or later: update it with 'brew upgrade whsp'
```

The command comes from how it was installed, found from the files, with no subprocess and nothing sent:

| Found | Command |
| :--- | :--- |
| Its own path, links resolved, under a Homebrew prefix (`/Cellar/whsp/`) | `brew upgrade whsp` |
| `/var/lib/pacman/local/whsp-cli-bin-*` (or `whsp-cli-*`) | `yay -Syu whsp-cli-bin` (or `whsp-cli`), "or your AUR helper" |
| `/var/lib/dpkg/info/whsp-cli.list` | `sudo apt update && sudo apt install --only-upgrade whsp-cli` |
| `/usr/bin/whsp` and `/etc/os-release` naming Fedora or RHEL (`ID`, `ID_LIKE`) | `sudo dnf upgrade whsp-cli` |
| Anything else (an archive, a build from source) | "download it from https://whsp.dev/update" |

`whsp --version` and everything offline keep working. A newer vault prints the same line with "this vault was saved by a
newer whsp" in place of the minimum.

### Bridge

`whsp bridge` sends `bridge/<version>` and checks `/v1/config` when it starts. Below the minimum it keeps running, so a
container doesn't restart in a loop, and:

- logs one line at start and once an hour while it lasts, never per message: `update required: this bridge (1.3.0) is too
  old for https://whsp.dev, which needs 1.4.0 or later: pull the new image and recreate the container`;
- answers each app that posts to it with the relay's `426 update_required`, passed on with its status and code like any
  other refusal (docs/BRIDGE.md, Answers), so Uptime Kuma or Grafana shows the reason in its own log;
- logs `refused 426 update_required` per message, as it logs every refusal.

docs/BRIDGE.md's Answers table gains the line, and its Running it says how to update the image once B1 settles the
registry.

### Web

No minimum: whsp-server serves the current web, so a fresh load is always current. A tab left open across a deploy is the
only old web, and it's handled in the page:

- SvelteKit's version check (`kit.version.pollInterval`, 15 min, and the `updated` store): once a deploy is seen, the next
  navigation inside the app is a full page load, and the inbox shows a `Notice` (accent, the refresh icon): "whsp was
  updated. Reload to get the new version." with **Reload**. Never reloaded by itself: it would lose a half-typed form.
- A vault newer than the tab knows, or an `update_required` refusal (an old tab's missing header once all minimums are set),
  reloads the page: the new page is the update. This replaces the web's read-only mode.
- The web sends `Whsp-Client: web/<version>` so the server can tell it from a client from before this release.

### The `/update` page

`https://whsp.dev/update`, a site page in all 14 locales: each platform's way to update (Google Play or the APK, the App
Store, Homebrew, both AUR packages, apt, dnf, the archive), the same commands as the CLI's table. It's the address every
refusal's `message` gives, so clients from before this release, which print or show only that, lead somewhere useful.

## Clients already shipped (1.2.x and older)

They send no header and don't know the code, so they're refused only on session routes, once the Android, iOS and CLI
minimums are all set, and then:

- **The apps** show their generic refusal, "The server refused this: update_required." (`error_refused`, which names the
  code): plain enough to act on, once someone opens the app.
- **Their notifications differ, and Android's is the cost of this design.** An iPhone's extension keeps opening most
  pushes itself, so 1.2.x iPhones keep showing messages. A 1.2.x Android app's sync is refused, so it **silently stops
  showing notifications** until it's opened or updated; Play's auto-update covers most phones. Before F6 sets the
  minimums, whsp.dev's logs say how many session requests still come without the header: set them when that's few.
- **The CLI** prints the server's `message` and the code: "This version of whsp is too old for this server. Update to 1.3.0
  or later: https://whsp.dev/update (update_required)". Its `whsp pub --pub` sends no header either, so it is never
  stopped: only CLIs from this release on are checked on the key routes.
- **An old web tab** shows the same refusal as the apps; a reload fixes it.

That's why the code's name is a sentence in itself and why `message` carries the URL: it's all these clients can show.

## Release steps (added to the checklists in F5; never automatic)

- **Android:** once the version is at 100 % in production on Play and has been for 24 h, and its `minSdk` is no higher
  than the version it replaces (a raised floor would strand phones that can't update), set `WHSP_MIN_ANDROID_VERSION` on
  whsp.dev and restart. docs/MOBILE.md, Phase R.
- **iOS:** likewise once the App Store shows it (Ready for Distribution and released) for 24 h, with the deployment target
  unchanged: `WHSP_MIN_IOS_VERSION`. docs/IOS.md, App Store review.
- **CLI:** a step 7 in AGENTS.md's Releasing the CLI, after step 6's checks: once the GitHub release, Homebrew, both AUR
  packages and pkg.whsp.dev carry it, `WHSP_MIN_CLI_VERSION`. A CLI minimum also stops cron jobs running `whsp pub`: say so in
  the release's notes when it goes up.
- **Bridge:** once the image is pushed for both architectures under the version's tag and `latest` (B1's registry),
  `WHSP_MIN_BRIDGE_VERSION`. A step in docs/BRIDGE.md's In Docker, where pushing the image is described.
- **Only when the release needs it:** a minimum goes up when older clients would get something wrong (a format, a kind, a
  route they misuse), said in that release's PLAN.md item, not on every release.
- **A version that platform shipped.** Android, iOS and the CLI share one version number, but a release can skip a platform
  (an iPhone-only 1.4.1): each minimum names a version that platform's store or packages actually carry.
- **The floor stays put.** The CLI's build needs no newer glibc or macOS than the version it replaces, or older systems
  can't update; the same rule as Android's `minSdk` and iOS's deployment target.
- **Restarting drops every socket.** Raising a minimum means a restart, so every app, `whsp sub` and bridge reconnects and
  is checked again; a socket is only checked when it opens. A `whsp sub` run as a service exits with the line each time
  and its supervisor restarts it: the line in its log is the notice.

## Shipping with webhook topics

- **The release that ships webhook topics (1.3.0) sets no minimum.** It's the first version that sends the header and
  knows `update_required`, so no client could be told usefully before it's out.
- **After it's fully live on Android, iOS and the CLI (F6),** those three minimums go to 1.3.0 on whsp.dev, and the bridge's
  once its first image is published (no older image exists, so it has nothing to retire). Then every client knows webhook
  topics, the old ones are told to update, and the workarounds go (Retiring).
- **Afterwards, webhook-like changes ship in two steps:** a release that understands the new thing, then, once its minimum is
  set everywhere, the feature turned on: the rule under Behaviour, New formats wait for the minimums. A new kind of topic
  is offered only when `/v1/config`'s minimums are at least the version that knows it.

## Retiring

- **In this release (F1–F4):** the rule that new formats wait for the minimums, in `client` (it's where the vault is
  written) and in the web, and with it the read-only "newer vault" mode on the web and in the app becomes the Update screen
  (a reload on the web): `topics_read_only`, `topics_vault_read_only`, `error_newer_vault`, `topic_webhook_url_missing_read_only`, the
  `editable` state and its samples go. `core` keeps `NewerVaultException` as the guard that raises it, and
  `newer_vault_vector` stays: every client must still refuse to write such a vault. PROTOCOL.md §4's "read, never written"
  becomes "refuse it and ask to update".
- **Once every minimum is 1.3.0 (F6):** H5's note that an older app shows a webhook topic as sealed, and anything else kept
  for clients older than 1.3.0 (F6 greps for them).

## Stress test (2026-12-08)

What a walk through releases and the code found, each fixed above:

- **A vault bump would lock out the platform still in review.** Fixed by New formats wait for the minimums.
- **iPhones open pushes without the server.** Fixed by the mark the extension reads; without it, messages still show.
- **1.2.x Android apps go quiet once the minimums are set.** Not fixable from the server; F6 waits for the logs.
- **One version number, several platforms.** A minimum names a version that platform shipped.
- **A new CLI build on a newer glibc or macOS** would strand older systems: the floor stays put.
- **Sockets are checked only as they open.** The restart that raising needs reopens them all.
- **To verify while building:** that Ktor's default request headers reach the WebSocket handshakes on every engine (F2),
  and a debug-only way to make the app claim an older version, so the Update screen and the push notice can be tried
  against a local server with a minimum (F3).

## Decisions (2026-12-08)

1. **Status code:** `426`, for the logs and analytics that see only the status; clients go by the code either way.
2. **Clients without the header:** no user-agent guessing. On session routes they're refused once the Android, iOS and CLI
   minimums are all set; on key routes never, since they can't be told from people's own scripts.
3. **Key routes and the bridge:** checked, for every client that sends the header. The bridge is its own platform with its
   own minimum, released with its image. Webhook URLs and header-less scripts aren't checked.
4. **Android:** our own Update screen with the store link, never Play's in-app update API, so the APK from GitHub keeps
   working without Play.
5. **Pushes on an outdated phone:** one replaced "Update whsp to read new messages." notification.
6. **Old web tabs:** no minimum; SvelteKit's version check with a Reload notice, and a reload on a newer vault or a refusal.
7. **When a minimum goes up:** only when a release needs it, by hand, 24 h after it's fully live in its store (for the
   bridge, its image pushed), with the OS floor unchanged.
8. **A soft "update available" nudge:** none; the stores already nudge.
9. **A new app on an old self-hosted server:** out of scope; clients keep treating absent fields as "the server doesn't do
   this", as `allow_webhooks` does.
