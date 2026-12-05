# whsp Protocol Specification (v1)

`whsp` separates **transport routing** from **message confidentiality**: the relay server routes opaque envelopes by derived topic IDs and never sees plaintext notifications, topic names, encryption keys, or vault contents.

---

## 1. Keys & Topic Identity

A recipient creates an asymmetric topic keypair on-device (`ECDH` over NIST `P-256`):

| Artifact | Prefix / Derivation | Role | Held By |
| :--- | :--- | :--- | :--- |
| **Public key** | `whsp_pub_<base64url(rawPub)>` (`65 B` uncompressed `P-256` point `0x04 \|\| X \|\| Y`) | Encrypts notifications (write-only) | Publishers (CI, servers, scripts) |
| **Secret key** | `whsp_sec_<base64url(v1 \|\| u16(65) \|\| rawPub \|\| u16(32) \|\| rawPriv)>` (`102 B`) | Decrypts notifications + derives `topic_id` | Subscribers (CLI, Web Vault, Mobile) |
| **Topic ID** | `base64url(SHA-256("whsp-topic-v1:" \|\| rawPub)[0..15])` (`22` chars) | Blind routing key on the relay | Relay + Publishers + Subscribers |

- Giving a server or GitHub Action `WHSP_PUB` lets it **publish** alerts without ever being able to **read** past or future messages on the channel.
- Deriving `topic_id` via domain-separated `SHA-256` ensures the server never observes human topic labels (like `prod-db-alerts`).

---

## 2. Sealed-Box Encryption (`v1`)

For every published `NotificationPayload`:

1. Publisher generates a fresh ephemeral `P-256` keypair `(ephPriv, ephPub)`.
2. Compute `sharedSecret = ECDH(ephPriv, recipientPub)`.
3. Derive a 256-bit content key using `HKDF-SHA256`:
   - `salt = recipientRawPub` (`65 B`)
   - `info = "whsp-v1:" || topicId || ":" || ephRawPub`
   - `okm = 32 bytes`
4. Serialize `NotificationPayload` (`title`, `body`, `priority`, `tags`, `click_url`, `actions[]`, `sent_at_ms`) as compact UTF-8 JSON. Each action item contains `{ "label": string, "url": string }` (up to 3 actions recommended).
5. Encrypt with `AES-256-GCM` (`96-bit` random IV, `128-bit` tag):
   - **AAD:** `"whsp-v1:" || topicId` (binds ciphertext strictly to the intended topic).
6. Encode envelope:
   ```text
   byte(0x01) || uint16_be(len(ephRawPub)) || ephRawPub || iv(12B) || ciphertext || tag(16B)
   ```
   and Base64URL-encode (no padding) into `PublishEnvelope.ciphertext`.

---

## 3. Blind Relay HTTP & WebSocket API (`v1`)

| Method / Route | Purpose | Notes |
| :--- | :--- | :--- |
| `GET /health` | Liveness probe | Returns `{"status":"ok","service":"whsp"}` |
| `GET /v1/config` | Deployment capabilities | Returns `{"version":1,"allow_signup":bool,"turnstile_site_key":string\|null}` |
| `POST /v1/topics/{topicId}` | Publish opaque `PublishEnvelope` | Rejects `> 64 KB` ciphertext (`413`) or malformed `topicId` (`400`); responds `202 Accepted` with assigned `RelayMessage`. `ttl_seconds` is clamped to `60..604800` (1 min to 7 days); each topic keeps its newest `200` messages |
| `GET /v1/topics/{topicId}/messages?since=<id>` | Fetch recent opaque messages | Returns stored non-expired `RelayMessage[]` after optional `since` cursor (an unknown cursor replays everything still stored) |
| `DELETE /v1/topics/{topicId}/messages/{id}` | Delete opaque message | `204`, or `404` if unknown |
| `WS /v1/topics/{topicId}/ws?since=<id>` | Subscribe to live stream | Replays buffered opaque messages after `since`, then streams live `RelayMessage` JSON text frames |

---

## 4. Zero-Knowledge Accounts, Encrypted Topic Vault & Recovery Key

All key derivation runs strictly client-side in both WebCrypto (`crypto.subtle`) and KMP `:core` using identical parameters:

### Client-Side Master Key Derivation
With `normalizedEmail = lowercase(trim(email))`:

1. `salt = UTF8("whsp-kdf-v1:" || normalizedEmail)`
2. `masterKey = PBKDF2-HMAC-SHA256(password, salt, iterations = 600_000, len = 32)`
3. Expand `masterKey` with `HKDF-SHA256` (`salt = empty`):
   - `auth_key = base64url(HKDF(masterKey, info = "whsp-auth-v1", len = 32))` — sent over TLS for server authentication; server stores `salt(16B) + SHA-256(salt || rawAuthKey)` and compares in constant time.
   - `password_unlock_key = HKDF(masterKey, info = "whsp-vault-v1", len = 32)` — never leaves the client.

### Two-Key Vault Wrapping & Recovery Key (`whsp_rec_...`)
- On signup, the client generates:
  - A random `32 B` `vault_data_key` (`AES-256-GCM`) used to encrypt `TopicVault` JSON (`AAD = "whsp-vault-v1"`).
  - A random `32 B` Recovery Key encoded as `whsp_rec_<base64url(rawRecovery)>` (displayed once).
- Derive split recovery subkeys via `HKDF-SHA256(salt = empty)` on the `32 B` raw recovery secret:
  - `recovery_auth_key = base64url(HKDF(rawRecovery, info = "whsp-recovery-auth-v1", len = 32))`
  - `recovery_unlock_key = HKDF(rawRecovery, info = "whsp-recovery-wrap-v1", len = 32)`
- Wrap `vault_data_key` twice (`base64url(iv(12B) || ciphertext || tag(16B))`):
  - `password_wrapped_key = AES-256-GCM(key = password_unlock_key, data = vault_data_key, aad = "whsp-wrap-v1:password")`
  - `recovery_wrapped_key = AES-256-GCM(key = recovery_unlock_key, data = vault_data_key, aad = "whsp-wrap-v1:recovery")`

### Authenticated Account & Vault Routes

| Method / Route | Auth | Purpose |
| :--- | :--- | :--- |
| `POST /v1/auth/signup` | Public (if `allow_signup`) | Creates account + initial encrypted vault (`revision = 1`) + returns Bearer `whsp_tok_...` |
| `POST /v1/auth/login` | Public | Verifies `auth_key`; returns `account_id`, `email`, `token`, and `vault` (`EncryptedVaultRecord`) |
| `POST /v1/auth/logout` | Bearer | Revokes current session token |
| `GET /v1/auth/me` | Bearer | Returns `{ account_id, email, created_at_ms }` |
| `GET /v1/account/vault` | Bearer | Fetches latest `EncryptedVaultRecord` |
| `PUT /v1/account/vault` | Bearer | Updates vault with optimistic locking (`expected_revision`; `409 Conflict` if stale) |
| `POST /v1/auth/recover/challenge` | Public | Verifies `(email, recovery_auth_key)` and returns current `EncryptedVaultRecord` so client can unwrap `vault_data_key` locally |
| `POST /v1/auth/recover/complete` | Public | Verifies `(email, recovery_auth_key)` and atomically rotates password verifier, recovery key, wrapped keys, and revokes old sessions; returns `AuthSessionResponse` with a fresh token |

Errors are `{"error": "<message>"}` with `400` (malformed), `401` (bad credentials or token; same message for an unknown email), `403` (sign-up closed or human check failed), `409` (duplicate email or stale `expected_revision`), `413` (body over 2 MB or vault over 1 MB) or `503` (human check unavailable). Wrapped keys must decode to exactly `60 B` (`iv(12) || key(32) || tag(16)`); `auth_key` and `recovery_auth_key` to exactly `32 B`.

### Server Storage
- `auth_key` and `recovery_auth_key` are stored as `salt(16B)` + `SHA-256(salt || rawKey)`; session tokens (`whsp_tok_<base64url(32B)>`) as `SHA-256(token)`.
- Vaults, wrapped keys, messages and pairing bundles are stored exactly as the client sent them (ciphertext).

---

## 5. Zero-Knowledge Browser-to-CLI Device Pairing (`whsp login`)

To authenticate the CLI without retyping the master password or letting the server see `vault_data_key`:

1. CLI generates an ephemeral P-256 keypair:
   - `cliPublicKey = whsp_pair_pub_<base64url(rawPub65)>`
   - `cliPrivateKey = whsp_pair_sec_<base64url(0x01 || u16_be(65) || rawPub65 || u16_be(32) || rawPriv32)>` (102 B, same layout as `whsp_sec_...`; carrying `rawPub` means no client has to derive it from the scalar, and WebCrypto can import it directly as JWK `{ x, y, d }`)
2. CLI calls `POST /v1/auth/device/start` with `{ cli_public_key, device_name }` and receives `{ pairing_id, user_code: "XXXX-XXXX", expires_at_ms }`.
3. CLI prints `https://whsp.dev/app/pair?code=XXXX-XXXX#pub=<cliPublicKey>` (fragment `#pub=` is never sent to the server).
4. In the unlocked browser `/app/pair`:
   - Browser fetches `GET /v1/auth/device/lookup?code=XXXX-XXXX` and verifies `server.cli_public_key === window.location.hash #pub=` to detect MITM substitution.
   - Browser calls `POST /v1/auth/device/mint-token` (`Bearer` web token) to mint an isolated CLI Bearer token (`whsp_tok_...`).
   - Browser seals `DeviceBundlePayload = { account_id, email, token, vault_data_key }` to `cliPublicKey` bound to `user_code`:
     - Ephemeral ECDH P-256 + `HKDF-SHA256(salt = cliRawPub, info = "whsp-pair-v1:" || userCode || ":" || ephRawPub, len = 32)` + `AES-256-GCM(aad = "whsp-pair-v1:" || userCode)`.
     - Envelope: `0x01 || u16_be(len(ephRawPub)) || ephRawPub || iv(12B) || ciphertext || tag(16B)` (Base64URL).
   - Browser submits `POST /v1/auth/device/approve` with `{ user_code, sealed_bundle }`.
5. CLI polls `GET /v1/auth/device/poll?pairing_id=...&code=XXXX-XXXX` (single-read: server deletes the pairing row immediately once `sealed_bundle` is returned), opens the bundle locally with `cliPrivateKey`, and stores `{ server, account_id, email, token, vault_data_key }` in `~/.config/whsp/session.json` (`0600`).

| Method / Route | Auth | Purpose |
| :--- | :--- | :--- |
| `POST /v1/auth/device/start` | Public | `{ cli_public_key, device_name }` → `201` `{ pairing_id, user_code, expires_at_ms }`; pairings live `10 min`; `503` past `1000` live pairings |
| `GET /v1/auth/device/lookup?code=` | Bearer | `DevicePairLookupResponse` (`status`: `pending` \| `approving` \| `approved`); `404` if unknown or expired. Codes match case- and dash-insensitively |
| `POST /v1/auth/device/mint-token` | Bearer | `{ user_code }` → `{ cli_session_token, cli_public_key, pairing_id }`; once per pairing (`409` after) |
| `POST /v1/auth/device/approve` | Bearer (same account that minted) | `{ user_code, sealed_bundle }` → `204`; `409` if not minted by this account |
| `GET /v1/auth/device/poll?pairing_id=&code=` | Public | `{ status: "pending" }` until approved, then `{ status: "approved", sealed_bundle }` exactly once; `404` if unknown, expired or already collected |

If a pairing expires after `mint-token` but before the CLI collects its bundle, the server revokes the minted session.

---

## 6. Running `whsp-server`

| Variable | Default | Meaning |
| :--- | :--- | :--- |
| `WHSP_HOST` / `WHSP_PORT` (or `--host` / `--port`) | `127.0.0.1` / `8080` | Listen address |
| `WHSP_DATA_DIR` | `data` | Directory holding `whsp.db` (SQLite) |
| `WHSP_ALLOW_SIGNUP` | `true` | `false` closes sign-up (create your own account first on a private server) |
| `WHSP_TURNSTILE_SITE_KEY` + `WHSP_TURNSTILE_SECRET` | unset | Require a Cloudflare Turnstile pass on sign-up (set both or neither) |
| `WHSP_WEB_DIR` | unset | Serve a built `web/` from the same origin (`200.html` SPA fallback for `/app`, `/app/pair`) |
| `WHSP_CORS_ORIGINS` | unset | Comma-separated browser origins allowed to call the API cross-origin |

Expired messages and pairings are swept every `60 s`.

---

## 7. Interoperability Test Vectors

Cross-platform parity between Kotlin `:core` (`jvm` + Native) and WebCrypto (`web/src/lib/crypto`) is verified continuously against [protocol/test-vectors.json](../protocol/test-vectors.json).
