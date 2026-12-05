# whsp (`whsp.dev`)

Zero-knowledge, end-to-end encrypted push notifications — built end-to-end in **Kotlin Multiplatform & Kotlin/Native**.

- **Blind relay:** The relay server routes opaque ciphertext envelopes by hashed `topic_id`s and never sees notification content, human topic names, or decryption keys.
- **Write-only publish keys (`whsp_pub_...`):** Hand servers, cron jobs, and CI pipelines a public key that can seal and send alerts without granting read access to the topic.
- **Single shared `:core`:** One pure Kotlin Multiplatform crypto & wire-protocol module powers the Kotlin/Native server, Kotlin/Native CLI, and future Android + iOS/NSE clients.

---

## Architecture

```text
whsp/
├── core/        # Shared KMP module (ECDH P-256 + HKDF-SHA256 + AES-256-GCM sealed boxes & models)
├── server/      # Kotlin/Native relay + zero-knowledge accounts (ktor-server-cio, WebSockets, SQLDelight SQLite; Linux & macOS)
├── cli/         # Kotlin/Native CLI (`whsp keygen`, `whsp pub`, `whsp sub`)
├── web/         # SvelteKit site and app; the crypto again on WebCrypto, checked against the same vectors
├── protocol/    # test-vectors.json: the byte-level contract every client passes
├── design/      # Design tokens shared by web and (later) mobile
└── docs/        # ARCHITECTURE.md (security model, modules), PROTOCOL.md (wire format, routes, settings)
```

[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) explains the security model; [docs/PROTOCOL.md](docs/PROTOCOL.md) has the cryptographic
and API details. What's next is in [PLAN.md](PLAN.md).

---

## Quickstart

### Build & Test

```bash
# Lint (ktlint, detekt, the web checks, shellcheck) and run the core & server test suites
scripts/lint.sh
./gradlew :core:jvmTest :core:macosArm64Test :server:macosArm64Test

# Link native Release binaries (macOS arm64)
./gradlew :server:linkReleaseExecutableMacosArm64 :cli:linkReleaseExecutableMacosArm64
```

### Run Relay & CLI Locally

```bash
# Terminal 1 — start local relay (SQLite in ./data; see docs/PROTOCOL.md §6 for WHSP_* settings)
./server/build/bin/macosArm64/releaseExecutable/whsp-server.kexe --host 127.0.0.1 --port 8080

# Terminal 2 — generate a topic keypair
./cli/build/bin/macosArm64/releaseExecutable/whsp.kexe keygen

# Subscribe (holds secret key)
./cli/build/bin/macosArm64/releaseExecutable/whsp.kexe sub \
  --server http://127.0.0.1:8080 \
  --sec "whsp_sec_..."

# Publish (holds write-only public key)
./cli/build/bin/macosArm64/releaseExecutable/whsp.kexe pub \
  --server http://127.0.0.1:8080 \
  --pub "whsp_pub_..." \
  --title "Deploy" \
  "Release v1.0 is live"
```

### Web App

Needs Node 24 or later.

```bash
cd web
npm ci                                  # exact versions from package-lock.json
npx playwright install chromium webkit  # once per machine, for the browser tests

npm run dev     # http://localhost:5173
npm run check   # svelte-check, Prettier, ESLint, Vitest (the crypto against protocol/test-vectors.json)
npm run e2e     # build, then Playwright on Chromium (desktop and phone) and WebKit, axe included
npm run fix     # Prettier and ESLint rewrite what they can
npm run build   # static site in web/build
```

`whsp-server` serves the built site from the same origin with `WHSP_WEB_DIR=web/build`; it answers `/app` and `/app/pair` with
`200.html`, which boots the app in the browser.
