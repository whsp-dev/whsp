# whsp Protocol Specification (v1)

`whsp` separates **transport routing** from **message confidentiality**: the relay server routes opaque envelopes by derived topic IDs and never sees plaintext notifications, topic names, or encryption keys.

---

## 1. Keys & Topic Identity

A recipient creates an asymmetric topic keypair on-device (`ECDH` over NIST `P-256`):

| Artifact | Prefix / Derivation | Role | Held By |
| :--- | :--- | :--- | :--- |
| **Public key** | `whsp_pub_<base64url(rawPub)>` (`65 B` uncompressed `P-256` point) | Encrypts notifications (write-only) | Publishers (CI, servers, scripts) |
| **Secret key** | `whsp_sec_<base64url(v1 \|\| pub \|\| priv)>` | Decrypts notifications + derives `topic_id` | Subscribers (CLI, Android, iOS) |
| **Topic ID** | `base64url(SHA-256("whsp-topic-v1:" \|\| rawPub)[0..15])` (`22` chars) | Blind routing key on the relay | Relay + Publishers + Subscribers |

- Giving a server or GitHub Action `WHSP_PUB` lets it **publish** alerts without ever being able to **read** past or future messages on the channel.
- Deriving `topic_id` via domain-separated `SHA-256` ensures the server never observes human topic labels (like `prod-db-alerts`).

---

## 2. Sealed-Box Encryption (`v1`)

For every published `NotificationPayload`:

1. Publisher generates a fresh ephemeral `P-256` keypair `(ephPriv, ephPub)`.
2. Compute `sharedSecret = ECDH(ephPriv, recipientPub)`.
3. Derive a 256-bit content key using `HKDF-SHA256`:
   - `salt = recipientRawPub`
   - `info = "whsp-v1:" || topicId || ":" || ephRawPub`
   - `okm = 32 bytes`
4. Serialize `NotificationPayload` (`title`, `body`, `priority`, `tags`, `click_url`, `sent_at_ms`) as compact UTF-8 JSON.
5. Encrypt with `AES-256-GCM` (`96-bit` random IV, `128-bit` tag):
   - **AAD:** `"whsp-v1:" || topicId` (binds ciphertext strictly to the intended topic).
6. Encode envelope:
   ```text
   byte(0x01) || uint16_be(len(ephRawPub)) || ephRawPub || iv_ciphertext_tag
   ```
   and Base64URL-encode (no padding) into `PublishEnvelope.ciphertext`.

---

## 3. Relay HTTP & WebSocket API (`v1`)

| Method / Route | Purpose | Notes |
| :--- | :--- | :--- |
| `GET /health` | Liveness probe | Returns `{"status":"ok","service":"whsp"}` |
| `POST /v1/topics/{topicId}` | Publish opaque `PublishEnvelope` | Rejects `> 64 KB` ciphertext (`413`) or malformed `topicId` (`400`); responds `202 Accepted` with assigned `RelayMessage` |
| `GET /v1/topics/{topicId}/messages?since=<id>` | Fetch recent opaque messages | Returns buffered `RelayMessage[]` after optional `since` cursor |
| `WS /v1/topics/{topicId}/ws?since=<id>` | Subscribe to live stream | Replays buffered opaque messages after `since`, then streams live `RelayMessage` JSON text frames |

---

## 4. Zero-Knowledge Accounts, Encrypted Topic Vault & Recovery Key

To keep multi-device setup effortless across Web, Android, iOS, and CLI without sacrificing zero-knowledge guarantees, accounts follow a **split-key vault** architecture designed for 100% parity between WebCrypto (`web/`) and KMP `:core`:

### Client-Side Master Key Derivation
On signup / login with `(email, password)` and an explicit domain-separated salt (`"whsp-kdf-v1:" || lowercase(trim(email))`):

1. Run **PBKDF2-HMAC-SHA256** (`600,000` iterations, `32`-byte master secret `masterKey`). The raw password never leaves the client.
2. Expand `masterKey` via **HKDF-SHA256** into two independent subkeys:
   - `auth_key = HKDF-SHA256(ikm = masterKey, info = "whsp-auth-v1", len = 32)` → sent over TLS (`base64url`) to authenticate sessions (server stores a salted hash / verifier of `auth_key`).
   - `vault_key = HKDF-SHA256(ikm = masterKey, info = "whsp-vault-v1", len = 32)` → never leaves the device; encrypts/decrypts the user's Topic Vault.

### Encrypted Topic Vault Blob
The vault JSON holds the user's topic metadata (`name`, `icon`, `created_at_ms`) alongside each topic's `TopicKeyPair` (`topic_id`, `public_key`, `private_key`). Before uploading (`PUT /v1/account/vault`), the client seals the vault JSON with **AES-256-GCM**:
- **Key:** `vault_key` (or `master_data_key` wrapped under both `vault_key` and `recovery_key`)
- **AAD:** `"whsp-vault-v1:" || account_id`

Logging in on any new device authenticates via `auth_key`, downloads the ciphertext vault blob, and unlocks all topics locally with `vault_key`.

### Recovery Key (Zero-Backdoor Password Reset)
Wrapping the vault data key with both `vault_key` and a client-generated `256`-bit random **Recovery Key** (`whsp_rec_...`, shown once at signup) lets users reset a forgotten password or recover their vault without giving the server decryption access.

---

## 5. Planned Delivery Roadmap (v0.2+)

1. **Accounts, Encrypted Vault & Persistence (`:core` + `:server` + `:cli`):**
   - PBKDF2 + HKDF account/vault primitives in `:core`.
   - SQLDelight SQLite persistence (accounts, opaque vaults, TTL message buffer, push device registrations) + account/vault routes in `:server`, plus `whsp login` in `:cli`.
2. **Astro Website & WebCrypto Dashboard (`web/`):**
   - Marketing/docs site (`whsp.dev`) paired with a client-side WebCrypto `/app` console for signup, topic creation, live encrypted feed, and QR device pairing.
3. **APNs/FCM Wake-Up & Mobile Apps (`mobile/`):**
   - HTTP/2 push dispatch (`ktor-client-curl` / `nghttp2`) to APNs and FCM.
   - Native UI clients linking `:core`: **Jetpack Compose** on Android and **SwiftUI** + 24 MB-safe **iOS Notification Service Extension (NSE)** (`WhspCrypto.open(...)` before display).
