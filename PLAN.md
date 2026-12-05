# Plan

What's next, in order. Each section has an ID for commits and handoffs to refer to. Remove an item when it's done, in the same
commit as the work; `git log` is the record of what's finished.

## v1: website, web app, server and CLI

Done so far: `core` crypto (sealed boxes, accounts, vault, recovery, pairing), `server` (SQLite, accounts, vault sync, recovery,
pairing, static serving), the CLI's `keygen`, `pub` and `sub` on raw keys, lint and test tooling, the `web` scaffold
and its WebCrypto port of the crypto (tested in Node, Chromium and WebKit), and `/app`'s accounts, recovery and topics.

### API: settle what clients read, before they're written

- [ ] **E3** API examples in `protocol/api-examples/`, written from what the server really sends (`WHSP_UPDATE_EXAMPLES=1`) and read
  by the web app's type tests.

### CLI

- [ ] **C1** `whsp login [--server <url>] [--name <device>]`: prints the pairing URL, polls, opens the bundle, writes
  `~/.config/whsp/session.json` (`0600`). `logout`, `whoami`.
- [ ] **C2** `whsp topics [list | add <name> | rm <name>] [--keys]` on the synced vault (re-read and retry on `409`).
- [ ] **C3** `whsp pub <topic>`: publish to a vault topic by name (needs C1, C2). Raw keys (`--pub`) work already.
- [ ] **C4** `whsp sub [<topic>]`: a vault topic by name, or all unmuted ones when none is named, each line saying which topic
  (needs C1, C2). Raw keys (`--sec`) work already.

### Web

- [ ] **W3** `/` landing (dark and paper-light, a live sealed-box inspector, no sign-up needed) and `/docs`.
- [ ] **W4** `/app`, the rest: the live stream of a vault's topics, desktop notifications, a test alert, key rotation and `⌘K`
  (accounts, recovery and topics are done).
- [ ] **W5** `/app/pair`: check `#pub=` against the server's copy, approve the CLI in one click.
- [ ] **W6** End to end: `whsp-server` serving `web/build`, the CLI signing in through it.

### Release readiness

- [ ] **R1** Link and run the Linux binaries (`scripts/linux-libs.sh` fetches Debian's SQLite); a smoke test on a Linux host,
  `whsp sub` included (the curl engine's WebSockets have never run).
- [ ] **R2** `SchemaTest` pinning the tables line for line; migrations from the first release on.
- [ ] **R3** `scripts/check.sh`: every check in order, stopping at the first failure.
- [ ] **R4** Who may delete a message: today anyone with the topic id, which a publish key also gives.
- [ ] **R5** `whsp-server` binds with `reuseAddress`: today a restart fails with `EADDRINUSE` while the last run's connections
  wait in TIME_WAIT (about 30 s on macOS).

## Later

- **M1** Mobile (v1.1): Compose Multiplatform + `compose-unstyled`, iOS Notification Service Extension linking `core`.
- **M2** Push wake-ups through APNs and FCM carrying only ciphertext.
