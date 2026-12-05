# Plan

What's next, in order. Each section has an ID for commits and handoffs to refer to. Remove an item when it's done, in the same
commit as the work; `git log` is the record of what's finished.

## v1: website, web app, server and CLI

Done so far: `core` crypto (sealed boxes, accounts, vault, recovery, pairing), `server` (SQLite, accounts, vault sync, recovery,
pairing, static serving), lint and test tooling.

### API: settle what clients read, before they're written

- [ ] **E1** Errors as `{error, message}`: a stable `snake_case` code a client acts on, in families (`bad_*` 400, `invalid_*` 401,
  `*_limit` 403, named codes otherwise), listed in `PROTOCOL.md`. Breaking, but nothing reads errors yet.
- [ ] **E2** `ApiConventionsTest`: every request and response field follows the wire naming (`snake_case`, `_at_ms`, `_id`,
  `_count`); every error code is in its family and in the docs.
- [ ] **E3** API examples in `protocol/api-examples/`, written from what the server really sends (`WHSP_UPDATE_EXAMPLES=1`) and read
  by the web app's type tests.
- [ ] **E4** Rate limits on login, recovery, pairing start and publish (`429` with `Retry-After`), aware of the real client address
  behind a reverse proxy.
- [ ] **E5** `X-Request-Id` on every response (a 500 quotes it), logging through Kermit, `405` with `Allow` for a wrong method.

### CLI

- [ ] **C1** `whsp login [--server <url>] [--name <device>]`: prints the pairing URL, polls, opens the bundle, writes
  `~/.config/whsp/session.json` (`0600`). `logout`, `whoami`.
- [ ] **C2** `whsp topics [list | add <name> | rm <name>] [--keys]` on the synced vault (re-read and retry on `409`).
- [ ] **C3** `whsp pub [<topic> | --pub <key>]` with `--title`, `--priority`, `--tag`, `--click`, `--action "Label=URL"`, stdin.
- [ ] **C4** `whsp sub [<topic> | --sec <key>]`: all unmuted vault topics when none is named; `--once`, `--limit`, `--json`.

### Web

- [ ] **W1** Scaffold `web/`: SvelteKit 2, Svelte 5, adapter-static (`fallback: '200.html'`), Tailwind v4, shadcn-svelte, Lucide,
  Inter and JetBrains Mono, Vitest. Its checks join `scripts/lint.sh`.
- [ ] **W2** `web/src/lib/crypto/` on WebCrypto, passing `protocol/test-vectors.json` in Vitest.
- [ ] **W3** `/` landing (dark and paper-light, a live sealed-box inspector, no sign-up needed) and `/docs`.
- [ ] **W4** `/app`: sign up (one-time recovery key, optional Turnstile), sign in, recover; topics, live stream, desktop
  notifications, publish-key snippets, test alert, key rotation, `⌘K`.
- [ ] **W5** `/app/pair`: check `#pub=` against the server's copy, approve the CLI in one click.
- [ ] **W6** End to end: `whsp-server` serving `web/build`, the CLI signing in through it.

### Release readiness

- [ ] **R1** Link and run the Linux binaries (`scripts/linux-libs.sh` fetches Debian's SQLite); a smoke test on a Linux host.
- [ ] **R2** `SchemaTest` pinning the tables line for line; migrations from the first release on.
- [ ] **R3** `scripts/check.sh`: every check in order, stopping at the first failure.
- [ ] **R4** Who may delete a message: today anyone with the topic id, which a publish key also gives.

## Later

- **M1** Mobile (v1.1): Compose Multiplatform + `compose-unstyled`, iOS Notification Service Extension linking `core`.
- **M2** Push wake-ups through APNs and FCM carrying only ciphertext.
