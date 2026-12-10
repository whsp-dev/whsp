<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="design/logo/whsp-mark-dark.svg">
    <img alt="" src="design/logo/whsp-mark-light.svg" width="72">
  </picture>
</p>

<h1 align="center">whsp</h1>

<p align="center">
  <strong>Private alerts from everything you run.</strong><br>
  Send an alert from any script, server or CI job with one line. It’s sealed on your machine, the relay carries only
  ciphertext, and only your devices can open it.
</p>

<!-- Google's and Apple's own badges, kept here so they never break. Both are PNGs 168 px high (Google's with its transparent
     margin trimmed, Apple's drawn from app-store.svg at 503 x 168) and carry `height` alone: GitHub turns `height="48"` into
     `height: auto; max-height: 48px`, so a file shorter than 48 px shows at its own height and one with a `width` is squeezed. -->
<p align="center">
  <a href="https://play.google.com/store/apps/details?id=dev.whsp.app"><img alt="Get it on Google Play" src="docs/badges/google-play.png" height="48"></a>
  <a href="https://apps.apple.com/app/id6843646378"><img alt="Download on the App Store" src="docs/badges/app-store.png" height="48"></a>
</p>

<p align="center">
  <a href="https://whsp.dev/app">Web app</a> ·
  <a href="#get-whsp">Get whsp</a> ·
  <a href="#quick-start">Quick start</a> ·
  <a href="#hosted-at-whspdev">Free hosted service</a> ·
  <a href="#cli">CLI</a> ·
  <a href="#self-hosting-on-linux-systemd">Self-hosting</a> ·
  <a href="https://whsp.dev">whsp.dev</a>
</p>

```bash
whsp pub alerts "backup finished"
```

## How it works

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/readme/how-it-works-dark.gif">
    <img alt="Three panes. On your machine, whsp pub seals a message. The relay sees only a route, a topic id and the bytes of an envelope. Your devices open it and show the notification." src="docs/readme/how-it-works-light.gif" width="100%">
  </picture>
</p>

The demo from [whsp.dev](https://whsp.dev), where the encryption is real and runs in your browser: a message is sealed on the
machine that sends it, the relay stores and forwards an envelope it can't open, and your devices open it with a key only they hold.

- **Blind relay:** The relay server routes opaque ciphertext envelopes by hashed `topic_id`s and never sees a sealed topic's
  notification content, human topic names, or decryption keys. A webhook topic, if you choose one, is sealed by the server as
  each message arrives (see Topics, below).
- **Write-only publish keys (`whsp_pub_...`):** Hand servers, cron jobs, and CI pipelines a public key that can seal and send
  alerts without granting read access to the topic.
- **Accounts like a password manager's:** Keys are made on your device, and the server stores only what it can't open. A
  recovery key, shown once at sign-up, means a forgotten password loses nothing.
- **Single shared `:core`:** One pure Kotlin Multiplatform crypto & wire-protocol module powers the Kotlin/Native server,
  Kotlin/Native CLI, and the Android and iPhone/iPad apps. The web app does the same crypto with WebCrypto, and every client
  passes the same published test vectors.

[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) explains the security model; [docs/PROTOCOL.md](docs/PROTOCOL.md) has the
cryptographic and API details.

## Get whsp

Send from the machines that do the work. Read on the devices you carry.

- **Android:** [Google Play](https://play.google.com/store/apps/details?id=dev.whsp.app), or the APK from
  [the releases](https://github.com/whsp-dev/whsp/releases) (Play's own build, signed with the same key). Notifications,
  decrypted on the device.
- **iPhone and iPad:** [App Store](https://apps.apple.com/app/id6843646378). Notifications, decrypted on the device.
- **Web:** [whsp.dev/app](https://whsp.dev/app). Sign up, manage topics and read them in any modern browser, with notifications
  even when its tab is closed.
- **CLI:** macOS (Apple Silicon) and Linux (x64, arm64): Homebrew, apt (Debian, Ubuntu), dnf (Fedora, RHEL, Rocky, Alma),
  the AUR (Arch Linux) or [the releases](https://github.com/whsp-dev/whsp/releases) (see [CLI](#cli)). `whsp pub` sends,
  `whsp sub` reads, and `whsp bridge` takes ntfy-style notifications from apps that only call a URL.

<p align="center">
  <img alt="The mobile app: the inbox in the dark theme, an urgent message opened on the device, and the inbox in the light theme." src="docs/readme/mobile.png" width="720">
</p>

## Quick start

Two minutes: an account, then the CLI on the machines that send. You read on your own devices: the web app, the mobile app or
`whsp sub` in a terminal.

1. **Make an account** in the [web app](https://whsp.dev/app) or the mobile app. Keep the recovery key it shows you: it's shown
   once.

2. **Install the CLI** on the machines that send. Pick yours in [Install](#install):
   [Debian and Ubuntu](#debian-and-ubuntu-apt), [Fedora, RHEL, Rocky and Alma](#fedora-rhel-rocky-linux-and-almalinux-dnf),
   [Arch Linux](#arch-linux-aur), [macOS](#macos-and-linux-with-homebrew) or
   [any other Linux](#any-other-linux-the-release-archive). On a Mac:

   ```bash
   brew install whsp-dev/whsp/whsp
   ```

3. **Sign this machine in.** It prints a link. Open it in the web app, check the code and approve.

   ```bash
   whsp login
   ```

4. **Make a topic and send.**

   ```bash
   whsp topics add alerts
   whsp pub alerts "backup finished"
   ```

5. **See it arrive.** It's in your inbox in the [web app](https://whsp.dev/app) and in the mobile app, signed in to the same
   account. Turn on notifications there and the next one reaches you with the app closed. In a terminal, `whsp sub` prints
   what's stored, then streams new messages:

   ```bash
   whsp sub alerts
   ```

6. **Give a server a send-only key.** On your machine, print the topic's publish key. On the server, set it and send: no
   sign-in, no read access.

   ```bash
   whsp topics key alerts > publisher.env
   # on the server, with WHSP_PUB_KEY from publisher.env
   whsp pub "backup finished"
   ```

There's no Windows CLI: use the web app in your browser, or run the Linux CLI inside WSL.

## Hosted at whsp.dev

You don't need to run anything. [whsp.dev](https://whsp.dev) is the hosted whsp, it's what the apps and the CLI use unless you
point them elsewhere, and it's free: no card needed. Pro gives an account more room, bought on the account page of the web app.

| On whsp.dev | Free | Pro |
| --- | --- | --- |
| Price | €0 | €3 a month or €30 a year |
| Topics | 5 | 100 |
| Messages a day | 250 | 5,000 |
| Messages kept for up to | 24 hours | 7 days |
| Devices with notifications | 3 | 20 |

Stripe takes the payment and is where it's changed or cancelled; the apps only follow the plan the account has. When Pro ends,
nothing is deleted: the five oldest topics keep taking messages and the others are paused until it's renewed or topics are
deleted.

Every feature is included, and that's enough for a home lab or a handful of servers. The hosted service can't read a sealed
topic's messages any more than a server of your own could: they're sealed on the machine that sends them and opened only on
your devices, and every topic's are stored only as ciphertext. We run the server, keep it updated and back it up, so there's nothing for you to look after.

[Make an account](https://whsp.dev/app) and follow the [quick start](#quick-start). Prefer to run it yourself? See
[Self-hosting](#self-hosting-on-linux-systemd): the same binary, with your own limits, for personal and other noncommercial use.

## Contents

- [Hosted at whsp.dev](#hosted-at-whspdev): the free hosted service and its limits
- [CLI](#cli): [install](#install) ([Debian and Ubuntu](#debian-and-ubuntu-apt),
  [Fedora, RHEL, Rocky and Alma](#fedora-rhel-rocky-linux-and-almalinux-dnf), [Arch Linux](#arch-linux-aur),
  [Homebrew](#macos-and-linux-with-homebrew), [the release archive](#any-other-linux-the-release-archive)), commands, keys,
  options, the bridge
- [Self-hosting on Linux (systemd)](#self-hosting-on-linux-systemd)
- [Development](#development): [repository layout](#repository-layout), [build and test](#build-and-test),
  [run the relay and CLI locally](#run-the-relay-and-cli-locally), [web app](#web-app), [Android app](#android-app),
  [iPhone and iPad app](#iphone-and-ipad-app)
- [Licence](#licence)

---

## CLI

### Install

Every way in installs the same `whsp` binary, for macOS on Apple silicon and Linux on x86-64 and arm64. Linux needs glibc and
zlib, which every mainstream distribution has. Check it worked with `whsp --version`.

#### Debian and Ubuntu (apt)

From the signed repository at [pkg.whsp.dev](https://pkg.whsp.dev/), so updates come with `apt upgrade`:

```bash
sudo install -d -m 0755 /etc/apt/keyrings
curl -fsSL https://pkg.whsp.dev/whsp.asc | sudo tee /etc/apt/keyrings/whsp.asc > /dev/null
echo "deb [signed-by=/etc/apt/keyrings/whsp.asc] https://pkg.whsp.dev/deb stable main" | sudo tee /etc/apt/sources.list.d/whsp.list
sudo apt update && sudo apt install whsp-cli
```

#### Fedora, RHEL, Rocky Linux and AlmaLinux (dnf)

From the same repository, so updates come with `dnf upgrade`. dnf shows the key's fingerprint on the first install
(`6DE8 7760 FF80 5C40 24E6 ACD8 2CD9 08C5 44FB F1BB`):

```bash
sudo curl -fsSL -o /etc/yum.repos.d/whsp.repo https://pkg.whsp.dev/whsp.repo
sudo dnf install whsp-cli
```

#### Arch Linux (AUR)

[`whsp-cli-bin`](https://aur.archlinux.org/packages/whsp-cli-bin) installs the release build;
[`whsp-cli`](https://aur.archlinux.org/packages/whsp-cli) builds it from source (x86-64 only). They conflict, so pick one, with
your AUR helper:

```bash
yay -S whsp-cli-bin    # or: paru -S whsp-cli-bin
```

Or without a helper:

```bash
git clone https://aur.archlinux.org/whsp-cli-bin.git && cd whsp-cli-bin && makepkg -si
```

#### macOS and Linux with Homebrew

The macOS binary is signed and notarised by Apple:

```bash
brew install whsp-dev/whsp/whsp
```

#### Any other Linux: the release archive

From [the releases](https://github.com/whsp-dev/whsp/releases): download the archive for your system (`x64` or `arm64`), check it
against `SHA256SUMS`, and put `bin/whsp` on your `PATH`:

```bash
arch=$(uname -m | sed 's/x86_64/x64/;s/aarch64/arm64/')
curl -fsSLO https://github.com/whsp-dev/whsp/releases/download/v1.2.0/whsp-1.2.0-linux-$arch.tar.gz
tar -xzf whsp-1.2.0-linux-$arch.tar.gz && sudo install whsp-1.2.0-linux-$arch/bin/whsp /usr/local/bin/whsp
```

### Commands

```text
whsp login [--server <url>] [--name <device>] [--force]  Sign this device in, approving it in your browser
whsp whoami [--check]                                    The email, server and device this one is signed in as
whsp logout                                              Revoke this device's token and delete its session
whsp topics [list]                                       Your topics: names, kinds, topic ids, publish keys
whsp topics add <name> [--webhook] | rm <name> [--yes]   Add a topic (with new keys) or remove one
whsp topics url <name> [--rotate]                        A webhook topic's URL, or a new one in its place
whsp topics key <name> [--secret]                        One topic's key as an env file, for a machine to use
whsp topics mute <name> | unmute <name>                  Leave a topic out of 'whsp sub' with no topic, or bring it back
whsp pub <topic> [msg]                                   Seal and send a notification; no msg reads stdin
whsp sub [<topic>]                                       Print stored messages, then stream new ones

whsp pub --pub <whsp_pub_...> [msg]                      Send with one topic's publish key, no sign-in
whsp sub --sec <whsp_sec_...>                            Read with one topic's secret key, no sign-in

whsp bridge [--listen <host:port>]                       Take ntfy-style notifications from apps and seal them here
```

```bash
whsp topics add backups && whsp topics key backups > backup.env   # the backup job's publish key
df -h / | whsp pub alerts --priority high --title "Disk"   # the message from stdin
whsp sub --once --json | jq -r '"\(.topic): \(.body)"'      # every unmuted topic's stored messages
```

- **Every topic belongs to an account.** `topics add` registers the new topic's id to your account (never its name or keys), and
  the server carries messages only for registered topics: anything else is refused with `unknown_topic`. `topics rm` unregisters
  it, so the server deletes its stored messages and its keys stop working everywhere.
- **Who holds what.** Your own devices sign in, and a session opens every topic. A machine that only sends to one topic (cron,
  CI, a NAS) gets that topic's publish key, which can send but not read: `whsp topics key alerts > publisher.env`. One that only
  reads a topic (a box showing alerts) gets its secret key: `whsp topics key alerts --secret > reader.env`. Neither needs a
  session, which would open everything; the topic is still your account's. Use the file as a systemd `EnvironmentFile`, a Docker
  `--env-file` or a CI secret, or in a shell: `set -a; . ./publisher.env; set +a`.
- **Two kinds of topic,** picked when one is made and fixed for its life. A sealed topic (the default) takes messages sealed
  before they leave, by `whsp pub`, a script or the bridge, so only your devices can read them. A webhook topic
  (`whsp topics add door --webhook`) takes JSON or plain text posted to its private URL, which `add` prints, from anything that
  can call one: `curl -d '{"title": "Door", "body": "Opened"}' https://whsp.dev/v1/hook/whsp_hook_...`. The server seals each
  message with the topic's public key as it arrives and keeps only the sealed copy, so it sees what a webhook topic's messages
  say on their way in, never a sealed topic's. Whoever holds the URL can send to the topic: `whsp topics url door` shows it
  again, and `--rotate` replaces it, stopping the old one at once. The body's shape is in
  [docs/PROTOCOL.md](docs/PROTOCOL.md) (§3, Webhooks). Services that send their own JSON (GitHub, Grafana, Alertmanager,
  Sonarr and Radarr, Diun, Netdata) post to the URL with `?template=<name>` on the end: the topic's Service tab in the web app,
  or Connect a service in the phone app, gives that URL and where to paste it.
- **Apps that can't run whsp** (Home Assistant, Uptime Kuma, Grafana: anything with an ntfy setting or that calls a URL) post to
  a webhook topic (an ntfy setting takes its URL as the server, with any word as the topic), or, to keep a topic sealed end to
  end, send to `whsp bridge`, which takes ntfy's publishing format and seals each message on its machine with the publish key
  in the request's path, where ntfy has a topic name: `curl -d "Backup done" http://127.0.0.1:8090/whsp_pub_...`. It listens on `127.0.0.1:8090`
  unless `--listen 0.0.0.0:8090` opens it to the network, which then carries plain text to it: keep it on a network you trust.
  In Docker: `scripts/bridge-image.sh`, then `docker run -d -p 8090:8090 whsp-bridge:dev`. [docs/BRIDGE.md](docs/BRIDGE.md) has
  the headers, the JSON, the answers and the image.

<details>
<summary><strong>Signing in, topics and muting</strong></summary>

- **Signing in:** `whsp login` prints `<server>/app/pair?code=XXXX-XXXX#pub=...` and tries to open it (`--no-browser` doesn't).
  Approve it where you're signed in to the web app, after checking the code matches: the browser seals this device's session and
  your vault key to a key made for this sign-in (docs/PROTOCOL.md §5), so no password is typed in a terminal. The session goes to
  `$XDG_CONFIG_HOME/whsp/session.json`, else `~/.config/whsp/session.json`, in a `0700` directory and readable only by you (`0600`):
  it holds the key to your whole vault. A session file others can read is refused, as ssh refuses a private key; `whsp logout` still
  revokes it. `whsp login --force` replaces a sign-in (after a revoked token, `invalid_token`), revoking the old token once the
  new one works. `whsp whoami --check` asks the server whether it still accepts this device.
- **Topics** live in your encrypted vault, synced through the server, which can't read it. A change made on another device at the
  same time is kept: the CLI re-reads the vault and applies its change again. Fields the CLI doesn't know, which a newer web app
  may add, are written back as they were. `rm` asks first unless `--yes`. A vault saved by a newer whsp asks you to update this
  one, and is neither used nor written until you do; a topic's own keys (`--pub`, `--sec`) still work.
- **Muting** a topic (`topics mute`, or the bell in the web app) leaves it out of `sub` with no topic and out of the inbox's
  All, on every device. Its messages still arrive, and `sub <name>` still reads them, as does the inbox with the topic picked.
  It is kept in your vault; each device with notifications on also tells the server its muted topic ids (`muted_topic_ids`),
  so no push goes out for them. The inbox follows muted topics too and only leaves them out of All.
- **By name or by key:** `pub` and `sub` take a topic's name (or its topic id) from your vault, on the server you signed in to.
  `sub` with no topic follows every unmuted one, each line saying which topic (`--json` adds a `topic` field). A key
  (`--pub` / `--sec`, or `WHSP_PUB_KEY` / `WHSP_SEC_KEY`) wins over a session. Prefer the variables: a key typed on the command
  line stays in your shell history.

</details>

<details>
<summary><strong>Options for <code>pub</code> and <code>sub</code>, and how long messages are kept</strong></summary>

- **`pub` options:** `--title`, `--priority` (`1`–`5` or `min` `low` `default` `high` `max`), `--tag` (repeat it or separate with
  commas), `--click <url>`, `--action "Label=URL"` (up to 3), `--ttl` (how long the relay keeps it: `1h`, `12h`, `1d`, `3d` or
  `7d`, or other hours or days from `1h`; default `3d`). A server keeps a message no longer than its `WHSP_MAX_TTL` (`7d` unless
  changed; whsp.dev keeps `24h`) and shortens a longer one; `pub` says when it runs out.
- **`sub` options:** `--once` (stored messages only, then exit), `--limit <n>` (exit after n messages across every topic, stored
  ones included), `--json` (one object per line, with `id`, `topic_id`, `created_at_ms`, `title`, `body`, `priority`, `tags`,
  `click_url`, `actions`, `sent_at_ms`, and `topic` for a topic by name), `--delete` (signed in: delete each message from the
  relay once shown, for a topic only this machine reads: other devices won't get it; only the account holding a topic deletes).
  Each message is opened on this machine; one the key can't open is skipped with a note on stderr. A dropped connection is
  retried.
- **Messages are kept for a while, not forever:** the relay holds each one until its `--ttl` runs out (and a topic's newest `200`),
  whether or not it was delivered, so a device that was offline catches up when it reconnects. When it goes (expired, deleted,
  or pushed out by newer ones) the relay tells every device following the topic, and the web app's inbox drops it on every
  screen.

</details>

<details>
<summary><strong>Server, logs and exit codes</strong></summary>

- **Server:** for `login` and keys, `--server <url>`, else `WHSP_SERVER`, else `https://whsp.dev`. Topics by name use the
  session's server.
- **Logs:** off by default. `WHSP_LOG=debug` (or `info`, `warn`, `error`) writes the client's log to stderr, one line each, to see
  why a command failed: requests and their causes, redacted (no keys, tokens or emails).
- **Exit codes:** `0` done, `1` refused (by the server, its message and error code on stderr; or not signed in, or no such topic)
  or the server couldn't be reached, `2` a usage error.
- **Updating:** a server may take only versions from some minimum on. An older whsp says so in one line, with the command that
  updates it as it was installed (`brew upgrade whsp`, your AUR helper, `apt`, `dnf`), or `https://whsp.dev/update`.

</details>

## Self-hosting on Linux (systemd)

Most people don't need this: [whsp.dev](#hosted-at-whspdev) is free, can't read a sealed topic's messages either, and keeps
every topic's only as ciphertext. If you like running
your own, run a relay with the same binary that serves whsp.dev, for personal and other noncommercial use (see
[Licence](#licence)).

`deploy/` installs `whsp-server` and the web app as a hardened systemd service on a Linux machine (Debian 13 / Raspberry Pi OS,
glibc, `libsqlite3` 3.40 or newer). From a clean `main` on a Mac:

```bash
deploy/push.sh user@host arm64        # or x64; builds the web app and the server, installs, asks for sudo on the machine
ssh -t user@host 'sudoedit /etc/whsp.env && sudo systemctl start whsp'
```

The first install only enables the service: fill in `/etc/whsp.env` first (made from `deploy/whsp.env.example`; every setting is
in [docs/PROTOCOL.md](docs/PROTOCOL.md) §6). It runs as user `whsp` with its database in `/var/lib/whsp`, listening on
`127.0.0.1` for a tunnel or reverse proxy on the same machine (`WHSP_TRUSTED_PROXIES=127.0.0.1` then gives each client its own
rate limits). Each deploy is tagged `server/<UTC date>.<n>`. Before a deploy that ships what people notice, `node
scripts/sync-changelog.mjs cut web` moves the web's unreleased change log items into today's release; commit it, then deploy
([design/changelog.md](design/changelog.md)). Running `deploy/push.sh` again updates the binary and the web app
and keeps the settings and data. It builds the web app on the Mac, so a server on its own domain runs it with
`WHSP_SITE_ORIGIN=https://whsp.example.com` ([Web app](#web-app)).

Point the CLI at it with `whsp login --server https://whsp.example.com`.

A server takes every version of the apps, the CLI and the bridge unless it's told otherwise. `WHSP_MIN_ANDROID_VERSION`,
`WHSP_MIN_IOS_VERSION`, `WHSP_MIN_CLI_VERSION` and `WHSP_MIN_BRIDGE_VERSION` (like `1.3.0`) each refuse what's older, which then
asks to be updated; a self-hosted server rarely needs them. whsp.dev raises one only once that release has reached everyone
(AGENTS.md, Releasing the CLI; docs/MOBILE.md, R-A6; docs/IOS.md, App Store review; docs/BRIDGE.md, In Docker).

Back up `/etc/whsp.env` and a copy of the database taken while it is open, never the live file (it is in WAL mode):
`sqlite3 /var/lib/whsp/whsp.db "VACUUM INTO '/path/to/copy.db'"`, run as user `whsp`.

---

## Development

whsp is built end-to-end in **Kotlin Multiplatform & Kotlin/Native**, with a SvelteKit site and web app.

### Repository layout

```text
whsp/
├── core/        # Shared KMP module (ECDH P-256 + HKDF-SHA256 + AES-256-GCM sealed boxes & models)
├── client/      # Shared KMP API client: every call the CLI and the mobile apps make to the server (Ktor)
├── server/      # Kotlin/Native relay + zero-knowledge accounts (ktor-server-cio, WebSockets, SQLDelight SQLite; Linux & macOS)
├── cli/         # Kotlin/Native CLI (`whsp login`, `whsp topics`, `whsp pub`, `whsp sub`, `whsp bridge`)
├── web/         # SvelteKit site and app; the crypto again on WebCrypto, checked against the same vectors
├── protocol/    # test-vectors.json: the byte-level contract every client passes
├── mobile/      # Compose Multiplatform: the Android and iPhone/iPad apps and their design system
├── design/      # Design tokens and the design language the web and the app share
├── deploy/      # The systemd service and the scripts that install it
└── docs/        # ARCHITECTURE.md (security model, modules), PROTOCOL.md (wire format, routes, settings)
```

[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) explains the security model; [docs/PROTOCOL.md](docs/PROTOCOL.md) has the cryptographic
and API details. What's next is in [PLAN.md](PLAN.md).

### Build and test

```bash
# Lint (ktlint, detekt, the web checks, shellcheck) and run the core, client, server and CLI test suites
scripts/lint.sh
./gradlew :core:jvmTest :core:macosArm64Test :client:macosArm64Test :server:macosArm64Test :cli:macosArm64Test

# Or every check in order, stopping at the first failure (--quick skips the browser tests)
scripts/check.sh

# Link native Release binaries (macOS arm64)
./gradlew :server:linkReleaseExecutableMacosArm64 :cli:linkReleaseExecutableMacosArm64

# The CLI's release archives (macOS arm64, Linux x64 and arm64: the binary, LICENSE and THIRD-PARTY-LICENCES.txt) in build/dist,
# at whsp.version from gradle.properties, the macOS one signed and notarised (scripts/dist.sh says how), with SHA256SUMS;
# `bundle exec fastlane android play_apk` adds Play's universal APK first
scripts/dist.sh
```

### Run the relay and CLI locally

```bash
# Terminal 1 — start the server with the web app (SQLite in ./data; see docs/PROTOCOL.md §6 for WHSP_* settings)
(cd web && npm ci && npm run build)
WHSP_WEB_DIR=web/build ./server/build/bin/macosArm64/releaseExecutable/whsp-server.kexe --host 127.0.0.1 --port 8080

# Sign up at http://127.0.0.1:8080/app, then in Terminal 2 sign the CLI in, approving it in that browser
alias whsp=./cli/build/bin/macosArm64/releaseExecutable/whsp.kexe
whsp login --server http://127.0.0.1:8080
whsp topics add alerts

# Subscribe: replays what's stored, then waits for more (Ctrl-C to stop)
whsp sub alerts

# Terminal 3 — publish
whsp pub alerts --title "Deploy" --tag ci "Release v1.0 is live"
```

Every topic belongs to an account, so the CLI needs a sign-in first, which the web app approves at `/app/pair`. The web app's
inbox at `/app` shows the same messages live as they arrive; `/app/topics` adds, mutes and removes topics, and sends a message
to one from the browser, sealed there as `whsp pub` would.

### Web app

Needs Node 24 or later.

```bash
cd web
npm ci                                  # exact versions from package-lock.json
npx playwright install chromium webkit  # once per machine: check and e2e both run browsers

npm run dev     # http://localhost:5173
npm run check   # svelte-check, Prettier, ESLint, Vitest (the crypto against protocol/test-vectors.json, in Node, Chromium and WebKit)
npm run e2e     # build, then Playwright on Chromium (desktop and phone) and WebKit, axe included
npm run fix     # Prettier and ESLint rewrite what they can
npm run build   # static site in web/build, with the bundle's third-party-licences.txt
```

`whsp-server` serves the built site from the same origin with `WHSP_WEB_DIR=web/build`; it answers `/app`, `/app/topics` and `/app/pair` with
`200.html`, which boots the app in the browser.

<details>
<summary><strong>The site's origin, the dev proxy and the browser tests</strong></summary>

The site's public origin is baked into the build: its canonical URLs, link previews, `sitemap.xml` and `robots.txt` name
`WHSP_SITE_ORIGIN` (`https://whsp.dev` when unset). A site served anywhere else builds with its own,
`WHSP_SITE_ORIGIN=https://whsp.example.com npm run build`. Search engines index `/`, `/privacy`, `/terms` and `/delete-account`
(`web/src/lib/site/pages.ts`); the app and `/human-check` say `noindex`, and `robots.txt` keeps crawlers out of `/app` and `/v1`.

`npm run dev` proxies `/v1` (WebSockets included) to a `whsp-server` on `http://127.0.0.1:8080`, so the app at
`http://localhost:5173/app` talks to it as if from one origin; `WHSP_DEV_API=http://127.0.0.1:9090 npm run dev` points it
elsewhere. Start the server in another terminal as in [Run the relay and CLI locally](#run-the-relay-and-cli-locally), with
`WHSP_DATA_DIR` on a scratch folder.

`npm run e2e` runs the site's pages against `build/` and the app's (`e2e/app/`) against a real `whsp-server` it starts on
`127.0.0.1:4174` with a temporary data directory, building the release binary first when the sources are newer. On macOS arm64
it also links the release `whsp` CLI the same way and signs it in through `/app/pair` (`e2e/app/cli-login.spec.ts`). Two runs less
than about 30 s apart can fail with `EADDRINUSE` until the server binds with `reuseAddress` (PLAN.md R5).

</details>

### Android app

Needs an Android SDK (`ANDROID_HOME`, or `sdk.dir` in `local.properties`); without one Gradle leaves `mobile/` out. A release
build talks to `whsp.dev`; a debug build to the development server on this machine, `http://localhost:8080`, which
`scripts/dev-server.sh` runs: `whsp-server` with the web app (sign-up's human check is its `/human-check` page, shown in a web
view, on Turnstile's test keys), its data in `build/dev-server`, and a dev account, `dev@example.com`, signed up the first time
(the password is in the script). Installing a debug build runs `adb reverse tcp:8080 tcp:8080`, so the device's localhost is
this machine's; the script does it too, for a device attached later. `-Pwhsp.server=<url>` picks another server.

```bash
scripts/dev-server.sh                                                      # leave it running; Ctrl-C stops it
./gradlew :mobile:androidApp:installDebug
./gradlew :core:connectedAndroidDeviceTest                                 # the test vectors on the attached device
```

The emulator's own name for this machine, `10.0.2.2`, isn't used: on Android 17 the web view never loads a page from it (it
doesn't fail, it waits), so the human check would never show. Plain HTTP is allowed in debug builds only.

To try Update whsp, start the server with a minimum (`WHSP_MIN_ANDROID_VERSION=9.0.0`), or have a debug build claim an older
version than its own: `-Pwhsp.claimVersion=0.1.0` (iPhone: `WHSP_DEBUG_CLAIMED_VERSION=0.1.0`). A release build claims none.

<details>
<summary><strong>Push wake-ups (Firebase)</strong></summary>

Notifications to browsers work on any server with nothing to set up: it makes its own web push key on first start. Push wake-ups
to the Android app need the Firebase service account the published app's project trusts (docs/MOBILE.md, decision 1), kept
outside the repository; `--check-push` proves the key and the project before the server starts (docs/PROTOCOL.md §4, Push, and
§6). The app reads its side, the project's `google-services.json`, from `~/.config/whsp/firebase/google-services.json` (or
`-Pwhsp.firebase=<path>`) when it's built; without it the app builds and runs, with no wake-ups:

```bash
WHSP_FCM_CREDENTIALS=~/.config/whsp/firebase/sender.json ./server/build/bin/macosArm64/releaseExecutable/whsp-server.kexe --check-push
```

</details>

### iPhone and iPad app

Needs a Mac with Xcode, [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`), and what the Android app
needs (a JDK and the Android SDK), since Gradle builds the shared Kotlin framework in the project's first build phase.
`mobile/iosApp/project.yml` is the project; `scripts/ios.sh` generates `Whsp.xcodeproj` from it (git-ignored) before each build.

A release build talks to `whsp.dev`; a debug build to the development server, as on Android (`scripts/dev-server.sh`, with
the dev account), which the simulator reaches as localhost; `WHSP_DEBUG_SERVER` picks another:

```bash
scripts/dev-server.sh                                        # leave it running
scripts/ios.sh run                                           # build, install and start on a simulator (WHSP_SIMULATOR picks one)
scripts/ios.sh test                                          # the app's XCTests (the Keychain) on a simulator
./gradlew :core:iosSimulatorArm64Test                        # the test vectors on a simulator
```

<details>
<summary><strong>On a real device, and push (APNs)</strong></summary>

For a real device, copy `mobile/iosApp/Local.xcconfig.example` to `mobile/iosApp/Local.xcconfig` (git-ignored) and set
`DEVELOPMENT_TEAM` to your Apple team's id; signing is automatic. `scripts/ios.sh device` builds a signed debug app; run it on an
attached iPhone or iPad from Xcode (`open mobile/iosApp/Whsp.xcodeproj`). A debug build on a device needs the Mac's address on the
local network in `WHSP_DEBUG_SERVER` (`http://192.168.1.20:8080`) and the server listening there (`WHSP_HOST=0.0.0.0`), and asks
for local network access the first time.

The app registers with APNs, and its Notification Service Extension opens each push on the device ([docs/IOS.md](docs/IOS.md),
§1 and §2.4). The server's side needs the Apple team's APNs key, kept outside the repository, with its key id, the team id and
the app's bundle id (docs/PROTOCOL.md §4, Push, and §6). `--check-push` proves Apple takes them before the server starts:

```bash
WHSP_APNS_KEY=~/.config/whsp/apple/AuthKey_ABC123DEFG.p8 WHSP_APNS_KEY_ID=ABC123DEFG WHSP_APNS_TEAM_ID=TEAM123456 \
  WHSP_APNS_TOPIC=dev.whsp.app ./server/build/bin/macosArm64/releaseExecutable/whsp-server.kexe --check-push
```

</details>

---

## Licence

whsp is source-available, not open source. [LICENSE](LICENSE) is the PolyForm Strict License 1.0.0 with two additional
permissions. The aim: whsp stays free for people, and companies use the hosted service rather than running their own.

- **For yourself:** use it and self-host it for personal, hobby and other noncommercial purposes, and change it for your own
  use. Don't share copies or changed versions, and don't let anyone outside your household use a changed one.
- **Charities, schools, public research and government** may use and self-host it as well (PolyForm's noncommercial
  organisations).
- **Companies** may use the official CLI (the bridge image included), web app and mobile apps with the hosted service at
  whsp.dev, for any purpose. Running whsp's server in a company, or a changed client, needs a separate licence.
- **Contributions:** whsp doesn't take pull requests. Bug reports and ideas are welcome as issues.
- **Third-party code** keeps its own licence: the web build's `third-party-licences.txt`, the CLI's `THIRD-PARTY-LICENCES.txt`
  and the apps' About screen list it with every licence's text.
