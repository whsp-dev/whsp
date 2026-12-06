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
- [ ] **W8** The landing's open decisions (`design/landing/IDEAS.md`): the licence, the repository URL and the headline, all
  placeholders on the page.
- [ ] **W10** The legal pages (`/privacy`, `/terms`, details in `web/src/lib/site/legal.ts`): the operator is named on request only
  (as on Wireway's pages); the owner confirms the country, whose law applies, and that `support@whsp.dev` receives mail; then a legal review
  before sign-up asks anyone to agree. Sign-up then says that creating an account accepts both, with links, on the web and in
  the app at once. They state facts from the code (storage, logs, backups, Cloudflare): a change to any of those updates the
  pages in the same commit, and the phone apps' push services go in before the apps ship: the server keeps each phone's push
  token, name and muted topic ids (docs/ARCHITECTURE.md, Security model 4), and Google sees when each wake-up goes to it.
- [ ] **W9** One component per look across the landing and the app: the app's header takes `Logo`, `TopicCard`'s send tabs
  `ui/tabs` (the same classes), and the landing's demo notifications `MessageCard`'s look. Settle the `$` prompt's colour:
  phosphor on the landing and the topics empty state, muted in `TopicCard`.

- [ ] **W15** A second language (`docs/LOCALISATION.md`, Adding a locale). The copy is in `web/messages/en-GB.json` and the legal
  pages in `src/lib/content/en-GB/`; a locale also needs: locale-prefixed URLs for the prerendered site (`/`, `/privacy`,
  `/terms`, Paraglide's `url` strategy with `urlPatterns` and a `reroute` hook), or it hydrates English pages in another language;
  a language switcher (`setLocale`) and the `localStorage` strategy to remember it, which the privacy policy and
  `e2e/app/flow.spec.ts`'s storage check then name; the translated messages, and the legal pages translated and legally reviewed,
  saying which language binds; `<html lang>` set in the browser for the app, whose pages aren't prerendered. The CLI's copy is
  English only.

### Webhooks: publishing from services that can't seal

Anything that only calls a URL (Home Assistant, Uptime Kuma, Grafana, Proxmox, GitHub, Stripe) can't seal a message, and the
relay never takes plain text (docs/ARCHITECTURE.md, Security model 11). So it reaches whsp through a bridge the person runs: it
seals with the topic's publish key and posts to the existing `POST /v1/topics/{topicId}`, so the relay and its wire don't change.

- [ ] **B1** `whsp bridge`: a CLI command and a Docker image that take ntfy's publishing format and seal it on the spot, so an
  app's existing ntfy settings work with only the URL changed. Stateless: the path is the publish key
  (`http://bridge.lan:8090/whsp_pub_…`), so there's no config, no account and no secret key, and a leaked URL can only send, like
  a leaked publish key. It takes a plain body to `/<key>` (POST or PUT) with `X-Title`, `X-Priority` (1–5 and ntfy's names),
  `X-Tags`, `X-Click` and `X-Actions` (`view` actions only, as `actions[]` holds a label and a URL; others are dropped) and their
  aliases; JSON to `/` with the key as `topic`; and GET `/<key>/publish` (`/send`, `/trigger`) with the same as query
  parameters. whsp's own `X-TTL` / `ttl` sets `ttl_seconds`. A body over what fits the relay's `64 KB` is refused with the relay's
  `413`, never cut. Listens on `127.0.0.1` unless told otherwise (the image on all addresses), since the hop to it is plain
  text: it belongs on the sender's host or a trusted network. Its sends share its address's rate limit. The input format is
  documented in `docs/BRIDGE.md`, and `protocol/bridge-cases.json` (a request in, the `NotificationPayload` out) is the cases the
  bridge and B2 both pass, as the crypto passes the vectors.
- [ ] **B2** The bridge as the person's own Cloudflare Worker, for services that need a public HTTPS URL (GitHub, Stripe): the
  same input and the same key-in-the-path URL, sealed with `web/src/lib/crypto` (WebCrypto runs in Workers), deployed with a
  Deploy to Cloudflare button from its own folder. Templates turn a service's JSON into a title and body
  (`?template=github|grafana|alertmanager`, as ntfy names them); B1 takes them too, with their cases in
  `protocol/bridge-cases.json`.
- [ ] **B3** Say it where people look: a Publishing section in `/docs` (W5) covering `whsp pub`, the bridge, the Worker, and the
  raw route with short seal-it-yourself examples (JS, Python, Go) checked against `protocol/test-vectors.json`; a Webhook tab on
  `TopicCard` beside Terminal and Test, with the Docker line and the deploy button, the key filled in; and a row in the landing's
  ntfy comparison saying that a service's webhook reaches whsp through a bridge the person runs, where ntfy takes it directly.

### Release readiness

- [ ] **R1** Run the Linux CLI (`scripts/linux-libs.sh` fetches Debian's SQLite); a smoke test on a Linux host, `whsp sub`
  included (the curl engine's WebSockets have never run). `whsp-server` for linuxArm64 runs on Debian 13 behind a tunnel
  (`deploy/`); its Turnstile check, which also goes through the curl engine, has passed there.
- [ ] **R7** First release through Homebrew: tap `whsp-dev/homebrew-whsp`, formula `whsp`, the CLI only (`whsp-server` isn't
  packaged anywhere: self-hosters build it). Needs a licence, a version the binary reports (`whsp --version`), the GitHub repo,
  and `scripts/dist.sh <version>` attached to release `v<version>`; then the formula's `url` and `sha256`. Linux joins after R1.
  A desktop app, if there is one, is the cask `whsp-app`, not `whsp`.
- [ ] **R8** Linux packages of the CLI, after R1, from the `whsp-dev/packages` repo: `scripts/dist.sh` also makes
  `whsp-<version>-linux-x64.tar.gz` and `linux-arm64` (the same layout, `bin/whsp`). Then the AUR's `whsp-bin` (drafted), the
  AUR's `whsp` built from source (x86_64 only), and apt (Debian, Ubuntu) and dnf (Fedora) repos at `pkg.whsp.dev`.

## Later

- **M1** Mobile (v1.1): Compose Multiplatform + `compose-unstyled`, iOS Notification Service Extension linking `core`.
  `docs/IOS.md` has the research: the gaps, push through APNs with the sealed message in the push, and a phased plan.
- **M2** Push wake-ups through APNs and FCM carrying only ciphertext.
- **C1** `whsp sub` with no topic on the one account socket (`WS /v1/account/ws`) rather than a socket per topic. That socket closes
  with `1008 invalid_token` when the CLI's session is revoked: `whsp sub` says it was signed out and stops instead of reconnecting.
- **C2** Desktop notifications from the CLI: `whsp sub --notify` shows each new message as a system notification (title, body,
  topic name), decrypted on the machine as now, so no push service sees anything. macOS through `osascript`, Linux through
  `notify-send`; the text goes in as arguments, never spliced into a script or a shell line. Stored messages it replays on start
  don't notify. Only while `sub` runs: a launchd or systemd user service example in the README keeps it running after login.
- **N1** Web push: done for desktop browsers and Android (notifications while closed, content opt-in). Still to do: a web app
  manifest so an iPhone or iPad can add whsp to its Home Screen and get them too, and a list of this account's phones and browsers
  on the account page; then key rotation for a topic and a `⌘K` command menu in the web app.
- **M3** QR codes for the phone: scan to sign it in (the `/app/pair` approval), or to take one topic's secret key, for someone
  else's phone that should get only that topic.
- **M4** The mobile apps take any server, `whsp.dev` by default, as the CLI does. Only the published apps hold the APNs and FCM
  keys, so a self-hosted server wakes a phone through a push relay on `whsp.dev` that carries only ciphertext, the way ntfy's
  `upstream-base-url` does; the relay decides who may use it (free and rate-limited at personal scale). Without it a self-hosted
  phone gets messages only while the app is open (iOS) or through a connection it holds open (Android).
- **P1** Passkeys with the WebAuthn PRF extension (`docs/PASSKEYS.md`): sign in and open the vault with a fingerprint, face or
  passkey, no password typed. The PRF output wraps the same `vault_data_key` as a third wrap beside the password's and the
  recovery key's, so the server still holds nothing that opens a vault, and a lost or flaky passkey costs a password prompt, never
  data. Web and server first (WebAuthn verified by hand on Kotlin/Native, a migration, the routes and `docs/PROTOCOL.md`, vectors
  for the wrap); recovery deletes every passkey and adding one asks for the password again. The phone app follows after a spike
  showing Credential Manager passes PRF through with the same output as the browser. The doc's open questions need the owner's
  answers first.
