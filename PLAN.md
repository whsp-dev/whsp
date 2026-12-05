# Plan

What's next, in order. Each section has an ID for commits and handoffs to refer to. Remove an item when it's done, in the same
commit as the work; `git log` is the record of what's finished.

## v1: website, web app, server and CLI

Done so far: `core` crypto (sealed boxes, accounts, vault, recovery, pairing), `server` (SQLite, accounts, vault sync, recovery,
pairing, static serving), the CLI (`keygen`, `login`, `logout`, `whoami`, `topics`, and `pub` and `sub` by name or raw key), lint
and test tooling, the `web` scaffold and its WebCrypto port of the crypto (tested in Node, Chromium and WebKit), and `/app`'s
accounts, recovery and topics.

### Decisions

- [ ] **D1** Who owns a topic. Today the relay carries any `topic_id`, so a topic needs no account (`keygen`) and anyone with a
  topic id may delete its messages (R4). Accounts could register their topic ids and the relay refuse the rest, at the cost of the
  server learning which topic ids are whose. Settle before W4/W5 and the first release (a breaking change after it).

### API: settle what clients read, before they're written

- [ ] **E3** API examples in `protocol/api-examples/`, written from what the server really sends (`WHSP_UPDATE_EXAMPLES=1`) and read
  by the web app's type tests.

### CLI

- [ ] **C6** Remove `whsp keygen` once `/app/pair` (W5) lets the CLI sign in, unless anonymous topics stay (see D1): it makes a
  topic no account holds. Kept until then, because without the approval page it is the only way to try the CLI.

### Web

- [ ] **W3** `/` landing (dark and paper-light, a live sealed-box inspector, no sign-up needed) and `/docs`.
- [ ] **W4** `/app`, the rest: the live stream of a vault's topics, desktop notifications, a test alert, key rotation and `⌘K`
  (accounts, recovery and topics are done).
- [ ] **W5** `/app/pair`: check `#pub=` against the server's copy, approve the CLI in one click.
- [ ] **W6** End to end: `whsp-server` serving `web/build`, the CLI signing in through it (its tests play the browser with `core`
  today).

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
