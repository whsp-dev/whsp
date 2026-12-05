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

### Web

- [ ] **W5** `/docs`: running the CLI and a relay, the security model in plain words, linked from the landing.
- [ ] **W6** The inbox opens every stored message (up to `200` per topic, `100` topics) on each load and reconnect: measure it on
  a slow phone and, if it drags, open what's on screen first.
- [ ] **W7** A dead connection the server never closed (a laptop waking, a proxy dropping it quietly) looks live in the browser,
  which can't see WebSocket pings: a client heartbeat, or reconnect when the tab becomes visible after a while.
- [ ] **W8** The landing's open decisions (`design/landing/IDEAS.md`): the licence, the repository URL and the headline, all
  placeholders on the page.
- [ ] **W9** One component per look across the landing and the app: the app's header takes `Logo`, `TopicCard`'s send tabs
  `ui/tabs` (the same classes), and the landing's demo notifications `MessageCard`'s look. Settle the `$` prompt's colour:
  phosphor on the landing and the topics empty state, muted in `TopicCard`.

### Release readiness

- [ ] **R1** Link and run the Linux binaries (`scripts/linux-libs.sh` fetches Debian's SQLite); a smoke test on a Linux host,
  `whsp sub` included (the curl engine's WebSockets have never run).
- [ ] **R2** `SchemaTest` pinning the tables line for line; migrations from the first release on.
- [ ] **R3** `scripts/check.sh`: every check in order, stopping at the first failure.
- [ ] **R6** Turn on SQLite's `foreign_keys`: the schema's `REFERENCES ... ON DELETE CASCADE` do nothing without it (no route deletes
  an account yet; unregistering a topic deletes its messages in code).
- [ ] **R5** `whsp-server` binds with `reuseAddress`: today a restart fails with `EADDRINUSE` while the last run's connections
  wait in TIME_WAIT (about 30 s on macOS).
- [ ] **R7** First release through Homebrew: tap `whsp-dev/homebrew-whsp`, formula `whsp`, the CLI only (`whsp-server` isn't
  packaged anywhere: self-hosters build it). Needs a licence, a version the binary reports (`whsp --version`), the GitHub repo,
  and `scripts/dist.sh <version>` attached to release `v<version>`; then the formula's `url` and `sha256`. Linux joins after R1.
  A desktop app, if there is one, is the cask `whsp-app`, not `whsp`.
- [ ] **R8** Linux packages of the CLI, after R1, from the `whsp-dev/packages` repo: `scripts/dist.sh` also makes
  `whsp-<version>-linux-x64.tar.gz` and `linux-arm64` (the same layout, `bin/whsp`). Then the AUR's `whsp-bin` (drafted), the
  AUR's `whsp` built from source (x86_64 only), and apt (Debian, Ubuntu) and dnf (Fedora) repos at `pkg.whsp.dev`.
- [ ] **R9** Revoking a session (sign-out, "sign out everywhere") doesn't close an account socket it opened: that socket keeps
  receiving ciphertext and removals until it drops. Close the revoked token's sockets.

## Later

- **M1** Mobile (v1.1): Compose Multiplatform + `compose-unstyled`, iOS Notification Service Extension linking `core`.
- **M2** Push wake-ups through APNs and FCM carrying only ciphertext.
- **C1** `whsp sub` with no topic on the one account socket (`WS /v1/account/ws`) rather than a socket per topic.
- **N1** Notifications through web push, replacing in-tab desktop notifications; then key rotation for a topic and a `⌘K`
  command menu in the web app.
- **M3** QR codes for the phone: scan to sign it in (the `/app/pair` approval), or to take one topic's secret key, for someone
  else's phone that should get only that topic.
- **M4** The mobile apps take any server, `whsp.dev` by default, as the CLI does. Only the published apps hold the APNs and FCM
  keys, so a self-hosted server wakes a phone through a push relay on `whsp.dev` that carries only ciphertext, the way ntfy's
  `upstream-base-url` does; the relay decides who may use it (free and rate-limited at personal scale). Without it a self-hosted
  phone gets messages only while the app is open (iOS) or through a connection it holds open (Android).
