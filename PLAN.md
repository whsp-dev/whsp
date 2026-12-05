# Plan

What's next, in order. Each section has an ID for commits and handoffs to refer to. Remove an item when it's done, in the same
commit as the work; `git log` is the record of what's finished.

## v1: website, web app, server and CLI

Done so far: `core` crypto (sealed boxes, accounts, vault, recovery, pairing), `server` (SQLite, accounts, vault sync, recovery,
pairing, static serving, topics registered to accounts), the CLI (`login`, `logout`, `whoami`, `topics`, and `pub` and `sub`
by name or by one topic's key), lint and test tooling, the `web` scaffold and its WebCrypto port of the crypto (tested in Node,
Chromium and WebKit), `/app`'s accounts, recovery and topics, and `/app/pair`, which approves `whsp login` (tested end to end
with the real CLI).

### API: settle what clients read, before they're written

- [ ] **E3** API examples in `protocol/api-examples/`, written from what the server really sends (`WHSP_UPDATE_EXAMPLES=1`) and read
  by the web app's type tests.

### Web

- [ ] **W3** `/` landing (dark and paper-light, a live sealed-box inspector, no sign-up needed) and `/docs`.
- [ ] **W4** `/app`, the rest: the live stream of a vault's topics (leaving muted ones out), desktop notifications, a test alert,
  key rotation and `⌘K` (accounts, recovery, topics registered to the account and muting are done).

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
- **M3** QR codes for the phone: scan to sign it in (the `/app/pair` approval), or to take one topic's secret key, for someone
  else's phone that should get only that topic.
