# whsp architecture

Zero-knowledge, end-to-end encrypted push notifications: an E2EE alternative to ntfy.sh. Kotlin Multiplatform for the crypto,
server and CLI; SvelteKit for the website and web app. The wire format, routes and settings are in [PROTOCOL.md](PROTOCOL.md).

## Security model

1. **The relay sees only ciphertext.** It routes envelopes by `topic_id` (a hash of the topic's public key) and never holds a
   decryption key, a topic name, a password or anything inside a vault. One kind of topic, chosen by its owner when it's made,
   works differently: a webhook topic's messages reach the server as they were sent, and it seals each one on arrival (11).
2. **Write-only publish keys (`whsp_pub_...`).** Servers, NAS boxes, Home Assistant, CI and cron jobs get one per topic. A leaked
   key can send to that topic and nothing else: no past or future messages, no account access.
3. **Every topic belongs to an account.** The client registers a new topic's `topic_id` (not its name or keys), and the relay
   carries nothing for an id no account holds; only that account deletes its messages, and unregistering ends the topic. So the
   server learns which topic ids are whose and how busy each is, but nothing inside them. A machine given one topic's key
   uses that topic with no session. A topic is registered as sealed or webhook and stays that way for its life; a webhook
   topic also registers its public key (which only seals) and the server keeps `SHA-256` of its webhook token, never the token,
   which lives in the vault so every device can show the URL.
4. **What the relay sees, by design.** Not what a sealed topic's message says (a webhook topic's, as it arrives: 11), but around it: topic ids and which account holds each, when each
   message arrives and when a device connects or follows a topic, the size of each ciphertext, each message's `priority` and
   `ttl_seconds`, and the client's address. `priority` stays outside the ciphertext so the relay (and later the push services)
   can deliver urgent messages first; `ttl_seconds` so it knows when to remove a message. Padding sizes and hiding timing would
   cost more than they protect for alerts, so whsp doesn't; a topic whose priority or rhythm would say too much is better split.
   For delta sync it also keeps, per account, a number for each change (each message stored or removed, each topic unregistered)
   and, for `WHSP_MAX_TTL` after each removal, a tombstone: which message (or topic) went and when. So a deleted message leaves
   its id, topic and time of deletion on the server for up to that long, never its ciphertext. The numbers count one account's
   changes and are shown only to that account, never on a topic's own routes.
   For push to devices and browsers it keeps, per registered device: its push service's token (a browser's subscription endpoint
   and its public keys), the name the person gave it, which session registered it and when, and which topic ids it muted (so the
   server knows which topics a device ignores, never why). A device goes with its session, and one not registered again for 60
   days is deleted. An Android phone's wake-up goes through Google's FCM, which so learns that a phone got something and when,
   never what: the push says only `{"t":"sync"}`, and the app fetches and decrypts. A browser's goes through its own push service
   (Google's, Mozilla's, Apple's or Microsoft's), which learns the same and no more: the push is encrypted for that browser alone
   and padded to one size, and inside it the message is still sealed to its topic. An iPhone's can't be empty, because iOS wakes
   no app reliably for a push that shows nothing, so it follows the browser's model (8) through Apple's APNs: Apple sees a
   placeholder alert that says only that something arrived, one of three interruption levels made from the priority, and an
   opaque blob of one fixed size that only that phone can open, with the message inside still sealed to its topic. The phone
   makes the blob's key pair itself and registers the public half; the private half stays in its keychain, never on the server.
5. **Accounts without a server backdoor (the Bitwarden model).** Email and password sign in on the web, the CLI and later the apps.
   Keys are derived on the device (PBKDF2-HMAC-SHA256, 600,000 rounds, then HKDF): `auth_key` goes to the server, the unlock key
   never leaves the device. A random `vault_data_key` encrypts the **Topic Vault** (topic names, icons and `whsp_sec_...` keys), so a
   new device signs in and has every topic, with no keys copied by hand. It also seals each device's name before the device
   registers, so the account's device list is readable on its devices only: the server sees whether each is a device or a
   browser and when it was added and last active, which it needs to deliver and to clear out devices nobody uses.
6. **Recovery key (`whsp_rec_...`).** Made on the device at sign-up and shown once. It wraps the same `vault_data_key`, so a
   forgotten password loses nothing and the server still can't open the vault.
7. **CLI sign-in by browser approval (`whsp login`).** The CLI prints `/app/pair?code=XXXX-XXXX#pub=<cliPub>`; the signed-in browser
   checks the key, then seals `{ account_id, email, token, vault_data_key }` to it (ephemeral ECDH P-256). No password is typed in a
   terminal, and the server relays only ciphertext. A signed-out or locked browser signs in first and is brought back with the code
   and `#pub=` (still in the fragment); a key that differs from the server's copy is refused before anything is minted or sealed.
8. **Keys at rest in the browser: none, unless notifications show content.** The web app keeps the session token and
   `vault_data_key` in the tab's memory only, never in `localStorage`, `sessionStorage`, IndexedDB or a cookie, so nothing on disk
   opens the vault or acts as the account. A reload
   or a new tab asks for the password again (a lock screen naming the account); the only things remembered are the email and the
   theme, which open nothing. Signing out forgets the email too and revokes the token on the server. The cost is a password prompt
   per tab and per reload; a token left behind by a closed tab is valid on the server but known to no one.
   **The inbox's cache holds ciphertext only.** So a reload fetches only what changed, the web app keeps one IndexedDB database
   (`whsp-cache`): each message exactly as the server sent it (`id`, `topic_id`, `version`, `ciphertext`, `created_at_ms`,
   `priority`, `seq`, `expires_at_ms`), the sync cursor, how far down each list is known to be complete, how far this device's
   clock is off the server's, and the ids of removed messages and topics, for `30 d`, so a late copy of one can't come back.
   That's what the server itself holds and shows this account, so a copied profile learns nothing the server couldn't tell it;
   without the password nothing in it opens. A message leaves when its time to live runs out, offline too: hidden at once, deleted once the server confirms it or, offline, a day later (docs/PROTOCOL.md §3, Sync). Messages are decrypted in memory a page at a time, and pages far off screen drop their plaintext. The cache belongs to
   one account (another account signing in drops it), survives a reload and a lock, and is deleted on signing out. Every tab shares
   it and writes to it from its own connection; each write names the account and the cache's epoch, so a tab signed in to another
   account, or behind one that started the cache over, changes nothing in it (`web/src/lib/app/cache.ts`). A tab that finds it
   gone, or another account's, keeps its own in memory until it's next unlocked. The phone app
   keeps the same in SQLite (`whsp-cache.db`, out of backups), expiry and clock offset included, plus a read flag per message that
   never leaves the phone.
   **Notifications while the app is closed are off until turned on, per browser.** On, the browser holds a web push
   subscription and its service worker shows a notification for each push; the push carries the newest message still sealed to
   its topic (docs/PROTOCOL.md §4, Push), and without a key the notification says only that something arrived. A second setting,
   also off until turned on and explained where it's turned on, keeps the unmuted topics' names and secret keys in one IndexedDB
   database (`whsp-push`), so the notifications show each message's title and text. The keys are WebCrypto keys that can't be
   exported: script on the page can't read them out, but the browser keeps them in its profile, so someone with this browser's
   files could open those topics' messages, the ones in the cache and new ones, and publish to them. Nothing else is kept: no
   session token, no `vault_data_key`, no password, so they still can't sign in, change the vault or open other topics. The keys
   are rewritten on each unlock and change to the vault (a muted or deleted topic's goes), and deleted when the setting goes off,
   on signing out and when another account signs in.
9. **Keys at rest on the phone: sealed by the Android Keystore.** The app keeps one record, the account id, email, session token,
   `vault_data_key` and the encrypted vault as last fetched, sealed with AES-256-GCM under a Keystore key that never leaves the
   Keystore (in hardware where the phone has it), in a file in the app's no-backup folder, so the app opens without the password
   and the record leaves the phone in no backup. The password and the recovery key are never stored: the recovery key is shown
   once after sign-up, to be copied into a password manager or written down (the app offers no file, which would stay on the
   phone), and dropped once its end is typed back. The phone's own preferences hold only the email, for the lock screen. Lock
   deletes the record and its key and revokes the token, keeping the email; sign-out also forgets the email and the cache. A
   record the Keystore can no longer open (the key lost with a restore to another phone, say) is dropped, and the person signs in
   again. So someone with the unlocked phone in hand has the account, as with any app that stays signed in; a copied backup or
   storage dump has nothing that opens it. The human check at sign-up is the server's own `/human-check` page in a web view
   (Turnstile has no native library), which hands its pass to the app through a message channel only that page's origin can use:
   on Android a web message listener allowed for that origin alone, on iOS a WebKit message handler that drops any message whose
   frame isn't the main one or whose security origin isn't the page's.
10. **Hosted and self-hosted run the same binary.** `whsp.dev` is multi-user with optional Turnstile on sign-up; a private server
   closes sign-up (`WHSP_ALLOW_SIGNUP=false`) once its owner's account exists. Paying changes caps, never what the server can
   read: a server that sells Pro (`WHSP_STRIPE_WEBHOOK_SECRET`) learns from Stripe's signed webhook only the account's plan,
   its Stripe ids and each payment's amount and dates, never a card, and keeps hourly message counts per account (30 days) for
   the daily cap and its admin, never what the messages said. A server of your own sells nothing and has no plans.
11. **Sealed where it's sent, unless the topic is a webhook topic.** A sealed topic's messages are sealed by the sender, and no
   setting makes the server take plain text for one. Some senders can only call a URL (Home Assistant, Uptime Kuma, a router), so
   a person may instead make a topic a webhook topic, a choice said plainly where it's made and fixed for the topic's life. Such
   a topic is posted to at a private URL (`/v1/hook/<token>`), and the server sees each message's content as it arrives (as
   does any proxy in front of it), seals it at once with the topic's public key, the same `v1` sealed box a sender makes, and
   keeps no plain copy: nothing of it is logged, and what is stored is ciphertext like any other topic's. Reading still needs
   the secret key, which the server never holds, so its earlier and later messages stay closed to it; what it is trusted with
   is each message in passing. Whoever holds the URL can send to the topic, as with a publish key; a new URL stops the old one
   at once. For end-to-end sealing from a URL-only service, a
   bridge the person runs on their own host (`whsp bridge`, docs/BRIDGE.md) seals with a sealed topic's publish key and can send but never
   read.

## Modules

| Path | What | Targets |
| :--- | :--- | :--- |
| `core/` | The one implementation of the crypto (sealed boxes, KDF, vault, recovery, pairing) and the wire models | JVM, macOS, Linux, iOS |
| `client/` | The API client the CLI and the app share (docs/MOBILE.md, decision 11): every call to the server (sync and history pages included), the error codes, the topic and account WebSockets. Ktor on each platform's engine (OkHttp, Darwin, curl); it moves ciphertext and never decrypts | macOS arm64, Linux x64/arm64, Android where an Android SDK is found (iOS declared) |
| `server/` | `whsp-server`: Ktor CIO, WebSockets, SQLDelight SQLite, optional static web serving, web push to browsers (RFC 8291 encryption, VAPID signed ES256) and optional push wake-ups through FCM (its OAuth JWT signed RS256) and to iPhones through APNs (the same RFC 8291 encryption, its provider token signed ES256), all by cryptography-kotlin, outgoing HTTPS on Ktor's client | macOS arm64, Linux x64/arm64 |
| `cli/` | `whsp`: `login`, `logout`, `whoami`, `topics`, `pub`, `sub`, and `bridge`, which seals ntfy-style requests from apps (docs/BRIDGE.md) on Ktor's CIO server | macOS arm64, Linux x64/arm64 |
| `web/` | SvelteKit (adapter-static, Svelte 5, Tailwind v4, shadcn-svelte on bits-ui): site, docs, and the WebCrypto app (`/app` inbox, `/app/topics`, `/app/pair`) | Browser |
| `protocol/` | `test-vectors.json`: the byte-level contract every client is tested against; `api-examples/`: the server's real answers, which the web decodes | |
| `design/` | `tokens.json`, the design tokens (`scripts/sync-tokens.mjs` writes `web/src/lib/styles/tokens.css` and the app's `Tokens.kt`); `LANGUAGE.md`, the design language and component inventory | |
| `mobile/` | The Android app (docs/MOBILE.md): Compose Multiplatform on `compose-unstyled` and the same tokens; `shared` (the components, a debug catalogue) and `androidApp`. In the build only where an Android SDK is found | Android (iOS declared) |

The web app re-implements the crypto with WebCrypto (`crypto.subtle`) rather than sharing Kotlin, so the test vectors are what keep
the two byte-for-byte identical. Every primitive (P-256 ECDH, HKDF-SHA256, AES-256-GCM, PBKDF2-SHA256) was picked because WebCrypto
has it natively.

## Design system: "Precision Terminal"

Inspired by borgbackup.org: sharp and terminal-like, not rounded SaaS.

- `0px` corners everywhere (`--radius: 0rem`), `1px solid` hairline borders, `1px dashed` inner dividers, a `2px` top accent on hover
  and active, no `backdrop-filter` on anything that scrolls.
- The system's theme by default (dark when it gives none); light or dark when picked, remembered in `localStorage` `whsp.theme`.
  Dark: `#030604` canvas, `#09110c` surfaces, phosphor green `#22d045`. Paper light: `#f3f6f3` canvas, `#ffffff` surfaces,
  `#0b5e26` ink (7:1 contrast, no glow).
- JetBrains Mono for chrome, controls, keys, tags and snippets; Inter for notification titles and bodies; Lucide icons at 1.5 px.
- One component per recurring piece, in `web/src/lib/components/`: `Cursor` (the blinking block cursor: half an em wide, 0.9em
  tall, 0.1em below the baseline, `gap` after a heading), `Logo` (the mark, a `w` drawn as a fading sound wave, and the name; master files in `design/logo/`), `PageHeading`, `ThemeToggle`,
  `CopyButton`, `KeyField`, `Panel` (a hairline frame with a dashed label strip; `active` lights the top rule, `footer` adds a
  strip below), the `ui/tabs` underline tabs, and the site's `Section` (a landing band: the app's width, a heading sized like
  `PageHeading`), `Tag` (a status label sized like the app's chips: available, coming soon, planned, or a kind such as CLI; never a date) and
  `CodeBlock` (commands after a `$` prompt in a `KeyField` box, copied without it); the inbox's `Notice` (an alert's frame and tone, under `FormAlert` too), `EmptyState`, `LiveStatus`,
  `FilterSelect` and `LoadOlder` (the end of a paged list).
- The landing and the app share the header (logo, uppercase section links, outline buttons, the theme switch last), the
  `max-w-5xl px-4` width and the footer (`SiteFooter`; the app's leads back to the website first, and leaves the language
  switcher to the account page's panel there). Only the landing's hero is bigger than the app: its headline and lead, and `lg` buttons.
- Buttons: the solid default `Button`, with an icon, submits a form and is the one main action in its area; `outline` is for
  everything else. A terminal-styled prompt, where Enter sends, takes an outline `Send ↵`.
