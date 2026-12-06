# Product glossary

Shared product and security terminology for every whsp client. `en-GB` is the source of truth: [the web messages](../web/messages/en-GB.json) and [the Android and iOS strings](../mobile/shared/src/commonMain/composeResources/values/strings.xml) must use the exact same words for each term in every locale.

## Voice and address

Every locale keeps the voice in [design/LANGUAGE.md](../design/LANGUAGE.md) (§Voice): plain, direct sentences, no marketing, no exclamation marks, sentence case everywhere, curly quotes and apostrophes, and real ellipses (`…`).

Choose formal or informal second-person address **once per locale**, document it here before translating, and use it across the site, web app, mobile apps and notifications:

| Locale | Address | Notes |
| --- | --- | --- |
| `en-GB` | `you` / `your` | Source of truth. |
| `de` | `du` / `dein` | Informal second person, lowercase in running text (direct plain voice for developers and self-hosters; imperatives without `!`). |
| `fr` | _pending_ | Fill before Phase 4 translation (`tu` or `vous`). |
| `es` | _pending_ | Fill before Phase 4 translation (`tú`). |
| `pt-BR` | _pending_ | Fill before Phase 4 translation (`você`). |
| `it` | _pending_ | Fill before Phase 4 translation (`tu` or `Lei`). |
| `nl` | _pending_ | Fill before Phase 4 translation (`je` / `jij`). |
| `pl` | _pending_ | Fill before Phase 4 translation. |
| `tr` | _pending_ | Fill before Phase 4 translation (`sen`). |
| `ru` | _pending_ | Fill before Phase 4 translation. |
| `uk` | _pending_ | Fill before Phase 4 translation. |
| `ja` | _pending_ | Fill before Phase 5 translation. |
| `ko` | _pending_ | Fill before Phase 5 translation. |
| `zh-Hans` | _pending_ | Fill before Phase 5 translation. |

Later locales (`fr` through `zh-Hans`) add their column to the terminology table below before translating any strings for that locale.

## Terminology

| `en-GB` | Meaning | `de` |
| --- | --- | --- |
| `whsp` | Product and brand name (always lowercase) | `whsp` |
| `account` | User account holding an email, auth keys and encrypted vault | `Konto` (pl. `Konten`) |
| `sign in` | Authenticate to an account with email and password | `anmelden` / `Anmelden` |
| `sign up` / `create an account` | Register a new account | `registrieren` / `Konto erstellen` |
| `unlock` | Re-derive keys on a signed-in device whose vault is locked | `entsperren` / `Entsperren` |
| `lock` | Clear decrypted keys from memory while keeping the session | `sperren` / `Sperren` |
| `sign out` | End the active session on this device | `abmelden` / `Abmelden` |
| `recover account` | Regain access and set a new password using the recovery key | `Konto wiederherstellen` |
| `delete account` | Permanently erase the account, vault, messages and sessions | `Konto löschen` |
| `password` | Secret string entered to authenticate and unlock the vault | `Passwort` (pl. `Passwörter`) |
| `passphrase` | Multi-word password made of unrelated words | `Passphrase` |
| `recovery key` | One-time `whsp_rec_…` key shown at sign-up to reset a forgotten password | `Wiederherstellungsschlüssel` |
| `vault` | Client-encrypted store containing the account's topics and their keys | `Tresor` |
| `topic` / `topics` | Named notification channel belonging to an account | `Topic` (n., pl. `Topics`) |
| `topic ID` | Server-visible identifier derived from a topic's public key | `Topic-ID` |
| `mute` / `muted` | Exclude a topic from the main inbox and live subscriptions without deleting it | `stummschalten` / `stummgeschaltet` |
| `unmute` | Include a muted topic in the inbox and live subscriptions again | `Stummschaltung aufheben` |
| `message` | Decrypted notification payload (title, body, tags, action links) | `Nachricht` (pl. `Nachrichten`) |
| `inbox` | View showing decrypted messages from unmuted topics | `Posteingang` |
| `send` | Encrypt and submit a message to a topic | `senden` / `Senden` |
| `seal` / `sealed` | Encrypt locally so the relay never sees plaintext (`Vault sealed`) | `versiegeln` / `versiegelt` |
| `ciphertext` | Encrypted payload carried by the relay | `Geheimtext` |
| `plaintext` | Unencrypted message text before sealing or after opening | `Klartext` |
| `envelope` | Sealed binary/base64url message package sent to the relay | `Umschlag` |
| `publish key` | Write-only `whsp_pub_…` key that sends to one topic and cannot read | `Sendeschlüssel` |
| `secret key` | Read/decrypt `whsp_sec_…` key for a single topic | `Geheimschlüssel` |
| `session` | Authenticated device grant (`whsp_tok_…`) on the server | `Sitzung` (pl. `Sitzungen`) |
| `device` | A browser, phone or CLI terminal signed in to an account | `Gerät` (pl. `Geräte`) |
| `pair` | Link a CLI terminal to an account via browser approval | `koppeln` |
| `CLI sign-in` | Terminal authentication approved in a signed-in browser | `CLI-Anmeldung` |
| `approve sign-in` | Confirm a pending CLI pairing request | `Anmeldung bestätigen` |
| `approval code` (`short code`) | Short verification code shown on both terminal and browser during pairing | `Bestätigungscode` (`Code`) |
| `priority` | Message urgency level from 1 to 5 | `Priorität` |
| `min` / `low` / `default` / `high` / `max` | The five priority levels (`Min priority` … `Max priority` in channels) | `minimal` / `niedrig` / `normal` / `hoch` / `maximal` (`Minimale Priorität` … `Maximale Priorität`) |
| `lifetime` | How long the relay keeps a message (`Keep for`, `kept …`) | `Aufbewahrungsdauer` (`Aufbewahren für`, `gespeichert für …`) |
| `expires` / `expired` | When a message or pairing code stops being valid | `läuft ab` / `abgelaufen` |
| `relay` | Server component that stores and forwards only ciphertext | `Relay` (n.) |
| `server` | Hosted (`whsp.dev`) or self-hosted backend instance | `Server` (m.) |
| `self-host` / `self-hosting` | Run your own `whsp-server` instance | `selbst hosten` / `Self-Hosting` |
| `human check` | Anti-bot verification step during sign-up (Turnstile) | `Sicherheitsprüfung` |
| `notification` | System or browser alert shown when a message arrives | `Benachrichtigung` (pl. `Benachrichtigungen`) |
| `push wake-up` | Data-only push signal that wakes the mobile app to fetch messages | `Push-Wecksignal` (`aufwecken` as verb) |
| `theme` (`System`, `Light`, `Dark`) | Colour scheme setting | `Design` (`System`, `Hell`, `Dunkel`) |
| `tag` | Short label attached to a message or status badge | `Tag` (n./m., pl. `Tags`) |
| `action link` | Tap-through or button URL attached to a message | `Aktionslink` (pl. `Aktionslinks`) |
| `End-to-end encrypted` | Sealed on the sender and opened only on the user's devices | `Ende-zu-Ende-verschlüsselt` |
| `End-to-end encryption` | Cryptographic model where the server never holds decryption keys | `Ende-zu-Ende-Verschlüsselung` |

## Never translate

Leave these unchanged in every language (and wrap them in `{#code}…{/code}` inputs or `translate="no"` on the web per [docs/LOCALISATION.md](LOCALISATION.md)):

- **Product and reference names:** `whsp` (always lowercase), `ntfy`, `WebCrypto`, `Turnstile`, `Firebase`, `Home Assistant`, `Uptime Kuma`, `Grafana`, platform and package names (`macOS`, `Linux`, `Windows`, `iOS`, `Android`, `Ubuntu`, `WSL`, `Homebrew`, `Docker`, `apt`, `dnf`, `AUR`, `FCM`, `APNs`).
- **CLI commands, subcommands and flags:** `whsp pub`, `whsp sub`, `whsp login`, `whsp logout`, `whsp whoami`, `whsp topics` (`list`, `key`, `add`, `rm`, `mute`, `unmute`), `whsp bridge`, `whsp-server`, and all flags (`--pub`, `--sec`, `--server`, `--title`, `--priority`, `--tag`, `--click`, `--action`, `--ttl`, `--once`, `--limit`, `--json`, `--delete`, `--listen`, `--name`, `--no-browser`, `--force`, `--check`, `--secret`, `--yes`, `--check-push`, `--host`, `--port`, `--help`).
- **Environment variables:** `WHSP_*` (`WHSP_SERVER`, `WHSP_PUB_KEY`, `WHSP_SEC_KEY`, `WHSP_LOG`, `WHSP_HOST`, `WHSP_PORT`, `WHSP_DATA_DIR`, `WHSP_ALLOW_SIGNUP`, `WHSP_TURNSTILE_SITE_KEY`, `WHSP_TURNSTILE_SECRET`, `WHSP_WEB_DIR`, `WHSP_CORS_ORIGINS`, `WHSP_MAX_TTL`, `WHSP_FCM_CREDENTIALS`, `WHSP_FCM_PROJECT`, `WHSP_PUSH_CONTACT`, `WHSP_TRUSTED_PROXIES`, `WHSP_DEBUG_SERVER`), `XDG_CONFIG_HOME`.
- **Key and token prefixes:** `whsp_rec_…`, `whsp_pub_…`, `whsp_sec_…`, `whsp_tok_…`, `whsp_pair_pub_…`, `whsp_pair_sec_…`.
- **Wire, crypto and HTTP identifiers:** `topic_id`, `pbkdf2 · 600k`, `P-256`, `base64url`, HTTP headers (`X-Title`, `X-Priority`, `X-Tags`, `X-Click`, `X-Actions`, `X-TTL`), JSON field names, and server error codes (`bad_ttl`, `unknown_topic`, etc.).
- **Routes and URLs:** `/`, `/privacy`, `/terms`, `/delete-account`, `/human-check`, `/app`, `/app/sign-in`, `/app/sign-up`, `/app/recover`, `/app/pair`, `/app/topics`, `/app/account`, `/v1/*`, `whsp.dev`, `https://whsp.dev`, and any `https://…` URL.
- **Email addresses:** `support@whsp.dev` and stand-in addresses (`alice@example.com`, `ada@example.com`).
- **File names and paths:** `session.json`, `publisher.env`, `reader.env`, `whsp.db`, `whsp-recovery-key-*.txt`, `docs/BRIDGE.md`, `~/.config/whsp/session.json`.
- **Native language names in the language switcher:** e.g. `English`, `Deutsch`, `日本語` (marked `translate="no"`).
- **Debug catalogue sample strings:** `sample_*` entries in `mobile/shared/src/commonMain/composeResources/values/strings.xml` stay English.
