# whsp (`whsp.dev`) — Project Architecture & Decisions

Zero-knowledge, end-to-end encrypted push notifications — an E2EE `ntfy.sh` alternative built on an all-Kotlin Multiplatform / Kotlin/Native backend & core paired with a SvelteKit + `shadcn-svelte` (`bits-ui`) web experience.

---

## Core Product & Security Model

1. **Zero-Knowledge Account + Encrypted Topic Vault (Bitwarden model):**
   - Users sign up and log in with `email + password` across Web and `whsp` CLI (and future Android/iOS apps) — no manual copying of `whsp_sec_...` keys between personal devices.
   - All key derivation happens client-side using **PBKDF2-HMAC-SHA256 (`600,000` iterations)** + HKDF-SHA256 for **100% WebCrypto API + KMP parity**:
     - `auth_key` → sent to `whsp-server` for authentication (raw password never leaves the device).
     - `password_unlock_key` → stays strictly on-device; unwraps `vault_data_key`, which encrypts/decrypts the user's **Topic Vault** (`AES-256-GCM`) containing topic names, icons, and `whsp_sec_...` keys.
   - Logging in on a new device fetches the opaque encrypted vault blob and unlocks all topics locally.
   - **Recovery Key (`whsp_rec_...`):** Generated client-side on signup and displayed once so a user can recover their vault without a server backdoor if they forget their password.
   - **Device Pairing (`whsp login`):** Ephemeral P-256 ECDH browser approval (`/app/pair?code=XXXX-XXXX#pub=<cliPub>`) transfers `{ accountId, email, token, vaultDataKey }` end-to-end encrypted without retyping the master password or exposing `vaultDataKey` to the server.

2. **Write-Only Publish Keys (`whsp_pub_...`):**
   - Servers, NAS boxes, Home Assistant, CI pipelines, and cron scripts receive a write-only `whsp_pub_...` key per topic.
   - Compromise of a publisher key only grants send capability (`POST /v1/topics/{topicId}` with ephemeral ECDH `P-256` sealed-box envelopes); it reveals zero past or future messages and grants no account access.

3. **Hosted (`whsp.dev`) & Self-Hosted Parity:**
   - One `whsp-server` binary supports both multi-tenant hosted accounts (isolated vaults, optional Turnstile) and private self-hosted deployments (`WHSP_ALLOW_SIGNUP=false` after initial account creation).

---

## Stack & Repository Conventions

- **`:core` (Kotlin Multiplatform):** Single source of truth for E2EE sealed boxes (`ECDH P-256` + `HKDF-SHA256` + `AES-256-GCM`), PBKDF2 vault derivation, recovery keys, device pairing envelopes, and wire JSON models (`jvm`, `macosArm64`, `linuxX64`, `linuxArm64`, `iosArm64`, `iosSimulatorArm64`).
- **`:server` (Kotlin/Native):** `ktor-server-cio` + WebSockets + SQLDelight SQLite persistence + optional static web serving (`WHSP_WEB_DIR`), cross-compiled for `linuxArm64` / `linuxX64` / `macosArm64`.
- **`:cli` (Kotlin/Native):** `whsp` binary (`login`, `logout`, `whoami`, `topics`, `pub`, `sub`, `keygen`) reusing `:core`.
- **`web/` (SvelteKit + `shadcn-svelte` on `bits-ui`):** Static-built (`@sveltejs/adapter-static`, Svelte 5, Tailwind v4, `--radius: 0rem`, `@lucide/svelte`) marketing site + docs (`/`, `/docs`) and zero-knowledge WebCrypto client (`/app`, `/app/pair`).
- **`mobile/` (Planned v1.1):** Kotlin `:core` + **Compose Multiplatform + `composablehorizons/compose-unstyled`** sharing `design/tokens.json`, plus pure **SwiftUI** & 24 MB-safe **iOS Notification Service Extension (NSE)**.
- **Design System ("Precision Terminal"):** `design/tokens.json` is the single source of truth (generated into CSS via `scripts/sync-tokens.mjs`). Sharp `0px` corners (`--radius: 0rem`), `1px solid` / `1px dashed` hairline borders, `2px` top accent on hover/active, Phosphor Green (`#22d045` on `#030604` dark / `#0b5e26` 7:1 ink on `#f3f6f3` paper light), `JetBrains Mono` + `Inter`, zero `backdrop-filter` scroll jank.
- **Git & Protocol Hygiene:** Use Conventional Commits (`feat:`, `fix:`, `docs:`, `test:`, `chore:`) committed with `TZ=UTC`. Keep `docs/PROTOCOL.md` and `protocol/test-vectors.json` in sync whenever wire formats, endpoints, or cryptographic parameters change.
