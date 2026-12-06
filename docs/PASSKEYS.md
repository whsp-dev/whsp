# Passkeys and biometric unlock: research

Can whsp let people sign in or unlock with a fingerprint, a face or a passkey, in the web app and the Android app, without the
server ever holding something that opens a vault? Yes, with one mechanism: **passkeys with the WebAuthn PRF extension**, added
next to the password rather than in place of it. A "biometric unlock" that isn't backed by PRF is, on the web, a lock drawn in
JavaScript that a copied browser profile walks past. On Android the Keystore can enforce a fingerprint in hardware, so the app's
unlock is a separate, smaller job.

This is research written in December 2026. Nothing here is built; the routes, fields and names below are proposals.

## 1. How sign-in and unlock work today

Sources: `docs/PROTOCOL.md` §4, `docs/ARCHITECTURE.md` (Security model 5, 6, 8, 9), `web/src/lib/app/session.svelte.ts`,
`server/src/commonMain/sqldelight/dev/whsp/server/db/WhspDb.sq`.

**What the password derives.** On the device, `masterKey = PBKDF2-HMAC-SHA256(password, "whsp-kdf-v1:" || email, 600 000)`,
then HKDF gives two keys:

- `auth_key` (`info = "whsp-auth-v1"`): sent to the server, which keeps only `salt + SHA-256(salt || auth_key)`. It proves the
  account and nothing else.
- `password_unlock_key` (`info = "whsp-vault-v1"`): never leaves the device. It unwraps `vault_data_key`.

**The vault.** A random 32-byte `vault_data_key` encrypts the Topic Vault (topic names and secret keys) with AES-256-GCM. It is
wrapped twice and both wraps sit on the server beside the encrypted vault (`vault` table):

| Wrap | Key | AAD |
| :--- | :--- | :--- |
| `password_wrapped_key` | `password_unlock_key` | `whsp-wrap-v1:password` |
| `recovery_wrapped_key` | `recovery_unlock_key` from the recovery key | `whsp-wrap-v1:recovery` |

**What the server stores per account:** email, the two verifiers (`auth_*`, `recovery_*`), the encrypted vault and the two
wrapped keys, session token hashes. Nothing it holds opens the vault: that's the zero-knowledge property every option below must
keep.

**Recovery key (`whsp_rec_…`).** Random, shown once at sign-up. `recover/challenge` checks `recovery_auth_key` and hands back the
vault record; the client unwraps `vault_data_key` locally; `recover/complete` swaps in a new password verifier, a new recovery key
and both new wraps of the **same** `vault_data_key`, and revokes every session. The vault ciphertext never changes.

**There is no password change today.** Recovery is the only route that rewrites `password_wrapped_key`. A password change would be
the same shape (re-wrap the same `vault_data_key`), so it matters below only as "something that rewrites one wrap".

**"Locked" means different things on the two clients.**

- **Web:** the token and `vault_data_key` live in the tab's memory only. A reload or a new tab is "locked": nothing in memory,
  only the remembered email. Unlocking is a full sign-in (`POST /v1/auth/login` with a fresh `auth_key`, a new token), so a
  locked tab has no session at all. A refused token also locks. This is Security model 8: nothing on disk opens the vault.
- **Android:** the app keeps account id, email, token, `vault_data_key` and the vault sealed under an Android Keystore key, so it
  opens without the password. "Lock" deletes that record and its key and revokes the token; unlocking is again a full sign-in.
  `docs/MOBILE.md` lists fingerprint or face unlock under Later, "on top of the Keystore-wrapped session".

So on both clients today, "unlock" and "sign in" are the same operation: they need the password, because the password is the
only thing (besides the recovery key) that both proves the account and opens the vault.

## 2. The options

### A. Passkeys for sign-in only

WebAuthn replaces `auth_key` as the proof to the server. The vault still needs `password_unlock_key`.

- **Server stores**, per credential: credential id, COSE public key, signature counter, the backup flags (BE/BS), transports, a
  name the person gave it, created and last-used times. Public material only: zero knowledge holds.
- **Protocol:** a ceremony pair for registering (Bearer) and one for signing in (public), a list and a delete. Same routes as
  option B, without the wrapped key.
- **The catch:** the person signs in with a passkey and then still types the password to open the vault. Two prompts where
  there was one, and the password, still typed on every device, is still the thing a phishing page wants. The only gain is
  phishing-resistant *authentication*, and whsp's authentication alone opens nothing.
- **Recovery, password change, loss:** nothing interacts; the passkey only proves the account.

**Verdict:** safe but not worth building on its own. It is, however, half of option B: the server work is the same.

### B. Passkeys with the PRF extension (sign in and open the vault)

The PRF extension (`prf` in WebAuthn Level 3, CTAP2's `hmac-secret` underneath) makes the authenticator compute an HMAC with a
secret bound to the credential over a salt the site supplies. Same credential and same salt give the same 32 bytes, on every
device the passkey syncs to; the server never sees them. That output becomes a third wrapping key for the same
`vault_data_key`, exactly as the recovery key is a second one. Bitwarden documents this design for its own vault unlock
([Bitwarden: log in and unlock with passkeys](https://bitwarden.com/help/login-with-passkeys/),
[Bitwarden contributor docs: PRF](https://contributing.bitwarden.com/architecture/deep-dives/passkeys/implementations/relying-party/prf));
1Password offers passkey unlock in beta, but its support pages don't describe the mechanism
([1Password: passkeys](https://support.1password.com/passkeys/)).

**Key derivation (proposal, all WebCrypto-native):**

```
prf_salt    = SHA-256("whsp-prf-v1")                 # one fixed eval input, the same for every credential
prf_output  = authenticator PRF(credential, prf_salt) # 32 B, client side only
passkey_unlock_key  = HKDF-SHA256(prf_output, salt = empty, info = "whsp-passkey-wrap-v1", len = 32)
passkey_wrapped_key = AES-256-GCM(passkey_unlock_key, vault_data_key, aad = "whsp-wrap-v1:passkey")
```

The PRF output is input keying material, never the key itself, as Yubico advises
([Yubico: Developer's Guide to PRF](https://developers.yubico.com/WebAuthn/Concepts/PRF_Extension/Developers_Guide_to_PRF.html)).
A fixed eval input (rather than one per credential) lets the sign-in request carry one `prf.eval` without first knowing which
credential will answer, which keeps sign-in usernameless; a per-credential salt would need `evalByCredential` and so the
credential ids up front. The salt is not secret either way. Fixed HKDF and AES inputs go in `protocol/test-vectors.json` with a
made-up `prf_output`, so the web and Kotlin agree byte for byte; the authenticator's own step can't be vectored.

**Registering** (signed in and unlocked, so `vault_data_key` is in memory):

1. Re-prove the password (`auth_key` again, as `DELETE /v1/account` does). An unlocked tab left open must not be able to plant a
   passkey that opens the vault for good.
2. `navigator.credentials.create()` with `residentKey: "required"`, `userVerification: "required"`, `user.id` = the account id
   (random, no personal data), algorithms ES256 and RS256 (Windows Hello has historically used RS256), `extensions.prf.eval.first = prf_salt`.
3. If the response carries `prf.results.first`, use it; if it says only `prf.enabled` (many authenticators give no output at
   creation), call `get()` once at once for it. No output from either → the passkey can't open the vault: delete it on the
   server and say so (see open question 2 on keeping sign-in-only passkeys).
4. Send the attestation (`attestation: "none"`) and `passkey_wrapped_key`; the server verifies and stores both.

**Signing in or unlocking:** `get()` with an empty `allowCredentials` (discoverable, so no email and no way to ask "which passkeys
does this email have"), `userVerification: "required"`, `prf.eval.first = prf_salt`. The server finds the account by
`userHandle` and the credential id, checks the signature, and answers as `login` does (`account_id`, `email`, `token`, `vault`)
plus that credential's `passkey_wrapped_key`. The client unwraps and opens. On the web's lock screen this is an "Unlock with a
passkey" button beside the password field; a new laptop whose iCloud Keychain or Google Password Manager has the passkey signs
in and has every topic without the password ever being typed.

**What the server stores** (a new table, one numbered migration):

```
passkey (account_id, credential_id, public_key, sign_count, backup_eligible, backup_state, transports, name,
         passkey_wrapped_key, created_at_ms, last_used_at_ms)
```

plus short-lived ceremony challenges (a table with an expiry, as `device_pairing` has). Everything is public or ciphertext.
New metadata the server learns, to list in Security model 4: how many passkeys an account has, when each is used, whether it
syncs (BE/BS), and, if stored, the AAGUID, which names the provider (iCloud Keychain, 1Password…). Proposal: don't store the
AAGUID; the person names each passkey.

**Changes to `docs/PROTOCOL.md`** (§4, Errors, Server Storage), with the crypto in `test-vectors.json` in the same commit:

| Route | Auth | Purpose |
| :--- | :--- | :--- |
| `POST /v1/account/passkeys/options` | Bearer | `{ auth_key }`: creation options and a challenge |
| `POST /v1/account/passkeys` | Bearer | `{ challenge_id, attestation, name, passkey_wrapped_key }`: verifies and stores; `403 passkey_limit` past 10 |
| `GET /v1/account/passkeys` | Bearer | `[{ id, name, backup_state, created_at_ms, last_used_at_ms }]` |
| `DELETE /v1/account/passkeys/{id}` | Bearer | Removes one |
| `POST /v1/auth/passkey/options` | Public | Request options and a challenge (no email) |
| `POST /v1/auth/passkey` | Public | `{ challenge_id, assertion }`: `AuthSessionResponse` plus `passkey_wrapped_key` |

and one setting: the relying-party id and the origins allowed (`WHSP_WEBAUTHN_ORIGINS`, say, read in `ServerConfig.fromEnvironment`;
today the server knows only `WHSP_CORS_ORIGINS`, not the origin it serves `/app` from). The server must verify WebAuthn itself: parse `clientDataJSON` (type,
challenge, origin), `authenticatorData` (RP id hash, UP and UV flags, counter), CBOR for the COSE key, and check ES256 or RS256
signatures. There is no WebAuthn server library for Kotlin/Native; cryptography-kotlin already signs ES256 (VAPID) and RS256
(FCM) for the server, so verification is a CBOR decoder and careful parsing, not new crypto.

**Recovery.** `recover/complete` should **delete every passkey**. Recovery is what someone runs after losing control of the
account, and an attacker who knew the password could have added their own passkey; keeping passkeys would leave that door
open and, since `vault_data_key` doesn't change, it would still open the vault. The recovered person registers theirs again.

**Password change** (when it exists) rewrites `password_wrapped_key` only; passkeys keep working, because they wrap the same
`vault_data_key`. Offer "also remove all passkeys" there, for the same reason as recovery.

**Rotating `vault_data_key`** (nothing does today) would need every passkey's PRF output, which only its authenticator can give.
Bitwarden avoids this with a key pair per passkey: the PRF output opens a private key, and the vault key is sealed to its public
key, so anyone holding the vault key can re-seal it for every passkey. whsp already has that primitive (P-256 sealed boxes) and
could do the same later; until there is a rotation, wrapping the vault key directly is simpler, and a rotation can drop the
passkeys' wraps and ask for re-registration.

**A lost passkey:** the password and the recovery key still open everything, because the passkey wrap is always an extra wrap,
never the only one. The person deletes the lost passkey from the list on another device. A flaky provider (a PRF output that
changes, a bug) therefore costs a password prompt, never data; this matters because PRF bugs have destroyed data elsewhere (see
iOS 18.0 to 18.3 below).

**Several devices:** a synced passkey (iCloud Keychain, Google Password Manager, 1Password) is one credential with one PRF
secret on all of them: one row, one wrap. A device-bound one (a security key, an unsynced Windows Hello key) is one row per
authenticator. A limit of around 10 keeps the list readable.

**What a passkey alone can do.** With option B, whoever has the passkey and passes its user verification has the account and its
vault, as with the password. Deleting the account still asks for the password today; whether a fresh passkey assertion may stand
in is open question 4.

### C. Biometric unlock of an already signed-in browser

The idea: keep `vault_data_key` (and the token) in IndexedDB under a non-extractable WebCrypto key, and only use it after a
WebAuthn user-verification check (Touch ID, Windows Hello).

**Without PRF this is not a real lock.** A non-extractable `CryptoKey` can't be read out by script, but it can be *used* by any
script on the origin, and the browser keeps it in the profile on disk. Nothing ties it to the WebAuthn check: the check is an
`if` in our own JavaScript. Anyone with a copy of the profile, an XSS or a malicious extension unwraps the vault with no
fingerprint at all. That breaks Security model 8 ("nothing on disk opens the vault") for every account that turns it on, far
more than the existing notification setting does (which keeps only topic keys, never `vault_data_key` or a token).

**With PRF it becomes a local variant of B:** the PRF output wraps the stored `vault_data_key` and token in this browser, and the
copy on disk opens nothing without the authenticator. It needs no server change at all, but it is strictly less than B: it works
in one browser only, keeps a long-lived token on disk (sealed, but it can't be revoked by deleting the passkey), and does nothing
for a new device. Once B exists, the lock screen's "Unlock with a passkey" *is* this feature, with a fresh session each time.

**Verdict:** don't build C on the web. B covers it.

## 3. Platform support for PRF (December 2026)

Support has moved a lot in 2025 and 2026 and the sources disagree on versions; the most complete current table is a vendor's
(Corbado), built from its own tests and small community samples, last updated August 2026
([Corbado: Passkeys and WebAuthn PRF](https://www.corbado.com/blog/passkeys-prf-webauthn),
[Corbado: WebAuthn L3 support in credential managers](https://www.corbado.com/blog/webauthn-l3-credential-manager-support)).
Treat every row as "test it", not as a guarantee. PRF is in WebAuthn Level 3 and MDN documents it for both `create()` and
`get()`, noting that fewer authenticators give an output at creation
([MDN: WebAuthn extensions, prf](https://developer.mozilla.org/en-US/docs/Web/API/Web_Authentication_API/WebAuthn_extensions#prf)).

| Platform / provider | PRF | Notes |
| :--- | :--- | :--- |
| Safari 18+ on macOS 15+, iOS/iPadOS 18+, iCloud Keychain | Yes | Announced in Safari 18.0 ([WebKit](https://webkit.org/blog/15865/webkit-features-in-safari-18-0/)). Corbado reports iOS 18.0 to 18.3 bugs in cross-device use that could lose data, fixed in 18.4. Security keys only from Safari 26.4, with open WebKit bugs on common keys (Corbado) |
| Chrome on macOS, iCloud Keychain | Yes, Chrome 132+ (Corbado) | |
| Chrome, Google Password Manager (Android; macOS desktop) | Yes | Corbado: every GPM passkey supports PRF on Android; tested on macOS with Chrome 151. Windows and Linux desktop not reported |
| Chrome / Edge on Windows, Windows Hello | Yes, recently | Needs the February 2026 cumulative update (KB5077181) on Windows 11 24H2/25H2; PRF at creation from Chrome 147 (Corbado). Microsoft hasn't documented it; users report mixed results ([Bitwarden community thread](https://community.bitwarden.com/t/encryption-prf-via-windows-hello-passkey/94236)). **Unclear** |
| Edge, Microsoft Password Manager | No (in practice) | Creation works, every `get()` with PRF fails (Corbado) |
| Firefox desktop | Yes, 139+ (macOS, security keys); Windows Hello from 148 with the Windows update | (Corbado) Linux not reported |
| Firefox on Android | Yes, 149+ (Corbado) | Hybrid and security keys not measured |
| 1Password, Proton Pass, Enpass, Keeper as providers | Yes, at creation and sign-in | Corbado's tests, macOS + Chrome |
| Bitwarden as a provider | Partial | None on macOS + Chrome 151; works on Linux + Firefox; patchy on Android; none on iOS (Corbado) |
| Dashlane, NordPass | No | Dashlane uses PRF only for its own vault (Corbado) |
| Samsung Pass | At sign-in only | No output at creation, so registration needs the extra `get()` (Corbado) |
| KeePassXC | Not in a release | Pull request open (Corbado); KeePassDX on Android works |
| Security keys (YubiKey etc., `hmac-secret`) | Mostly yes in Chrome and Firefox | Some keys only if PRF was asked for at creation; Safari's support is new and buggy; not on iOS ([Yubico](https://developers.yubico.com/WebAuthn/Concepts/PRF_Extension/Developers_Guide_to_PRF.html)) |
| Cross-device (QR, phone as authenticator) | Yes on Windows, macOS, Android | iOS fixed from 18.4 (Corbado) |

What this means for whsp: Apple devices, Android with Google Password Manager, and 1Password users are covered well; Windows
Hello only on fully updated Windows 11; Bitwarden, Dashlane and Microsoft's manager users will fall back to the password. There is
no way to require PRF up front, so the client must detect it (no `prf` result) and never save a wrap it couldn't make.

## 4. The Android app

The app's two halves are different jobs, and the first needs no server change.

**Fingerprint or face unlock of the signed-in app (native C).** Unlike the web, Android enforces this in hardware. Today the
app's record is sealed under a Keystore key with no user-authentication requirement, and "lock" deletes it. Proposal: when the
person turns on biometric unlock, seal the record under a second AES key created with `setUserAuthenticationRequired(true)`,
`setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` (per-use, Class 3) and `setInvalidatedByBiometricEnrollment(true)`,
StrongBox where the phone has it; open it with `BiometricPrompt` and a `CryptoObject` around the cipher. "Lock" then keeps the
sealed record and drops the decrypted copy from memory instead of deleting it and revoking the token. A newly enrolled fingerprint
invalidates the key: the record can't be opened, so the app falls back to the password, as it already does for a record the
Keystore can't open ([Android: biometric authentication](https://developer.android.com/identity/sign-in/biometric-auth),
[Android Keystore](https://developer.android.com/privacy-and-security/keystore)). Two choices for the owner: whether to allow
`DEVICE_CREDENTIAL` (the screen-lock PIN) as well as biometrics (it makes the lock only as strong as the phone's PIN, and
`BIOMETRIC_STRONG | DEVICE_CREDENTIAL` isn't supported on Android 10 and below), and whether the app should lock itself after a
while in the background. Security model 9 changes wording ("lock keeps a sealed record"), no wire change.

**Passkeys with PRF in the app (B on Android).** Credential Manager (`androidx.credentials`, `CreatePublicKeyCredentialRequest`
and `GetPublicKeyCredentialOption` with WebAuthn JSON) uses the same passkeys as Chrome, so one passkey would work in both:

- The app must be associated with the relying-party domain through Digital Asset Links: `https://whsp.dev/.well-known/assetlinks.json`
  with `delegate_permission/common.get_login_creds` naming the app's package and signing-certificate fingerprints, served as
  `application/json` with no redirect ([Credential Manager prerequisites](https://developer.android.com/identity/credential-manager/prerequisites)).
  The server must also accept the app's origin, `android:apk-key-hash:<base64url SHA-256 of the signing certificate>`.
- **Self-hosted servers are the hazard.** The RP id is the server's domain, so the official app can use passkeys with a self-hosted
  relay only if that relay serves an `assetlinks.json` naming the official app. That can be a documented file to drop in, but it
  ties a self-hoster's passkeys to the official app's signing key. On the web, self-hosting works with no extra step.
- **Unclear: PRF through Credential Manager for native apps.** Google Password Manager passkeys support PRF and Chrome on Android
  returns it (Corbado's tests; a Google engineer said as much on the
  [W3C WebAuthn list in 2023](https://lists.w3.org/Archives/Public/public-webauthn/2023Oct/0126.html)), but Android's developer
  documentation never mentions the `prf` extension, and I found no official statement that Credential Manager passes it from
  `requestJson` to the provider and back in `clientExtensionResults`
  ([Android: passkeys](https://developer.android.com/identity/passkeys),
  [supported environments](https://developers.google.com/identity/passkeys/supported-environments)). One more thing to check: a
  browser hashes the PRF input (`SHA-256("WebAuthn PRF" || 0x00 || input)`) before `hmac-secret`; the app must get the *same*
  output for the same credential, or a passkey registered on the web won't open the vault in the app. A one-day spike settles
  both: register on whsp.dev in Chrome, sign in from a test build, compare outputs.

Keeping web and app consistent comes down to the same `prf_salt`, the same HKDF `info` and AAD, and one `passkey_wrapped_key` per
credential on the server, all pinned by the test vectors; the Kotlin side lives in `core/` like the rest of the crypto.

## 5. Recommendation

**Build first: the Android app's biometric unlock (native C).** It answers "fingerprint or face" where people expect it most,
needs no server or protocol change and no new crypto, and is already agreed in `docs/MOBILE.md` Later. Rough size: 2 to 4 days,
including the settings switch, the lock-screen prompt, the fallback when the key is invalidated, and the device test beside
`KeystoreSecretStoreDeviceTest`.

**Then: passkeys with PRF on the web (B), as an addition to the password.** It is the only way to get "sign in or unlock without
typing the password" on the web without breaking zero knowledge, and on a new device with a synced passkey it gives every topic
with no password at all. Keep the password and the recovery key as they are: passkeys are an extra wrap, enrolled only when PRF
works. Rough size: server 5 to 8 days (WebAuthn verification and CBOR by hand on Kotlin/Native, a migration, six routes, the
origin setting, tests against recorded real assertions), web 4 to 6 days (enrolment and the list on the Account page, the
lock-screen button, PRF detection and fallbacks, copy in `en-GB.json`, e2e with Chromium's virtual authenticator through the
DevTools protocol, whose options include PRF; WebKit can't run those specs), docs and vectors 1 day. About three weeks in all.

**Then, after a spike: passkeys in the Android app,** about a week once the spike shows PRF comes through Credential Manager with
the same output as the web.

**Don't build:** passkeys for sign-in only (A), or a web biometric lock without PRF (C).

**Risks**

- The server's WebAuthn verifier is hand-written security code on a platform with no library to lean on: signature, origin,
  RP id, challenge reuse and counter checks each need a test, and real assertions from several authenticators should be recorded
  as fixtures.
- PRF support is young and uneven (Windows Hello, Bitwarden, Microsoft's manager); people will meet "this passkey can sign in
  elsewhere but can't unlock whsp". The copy must say why and offer the password.
- A passkey is now as good as the password. Recovery must delete passkeys, and registering one must re-check the password.
- The web app's crypto is served by the server: a compromised server can serve script that reads the PRF output, as it can read
  the password today. Passkeys don't widen this, nor fix it.
- Data loss is avoided only while the passkey wrap is never the sole wrap. A future "passkey-only account" would change that and
  needs its own design.

**Open questions for the owner**

1. Are passkeys an addition to the password for good, or a step towards accounts with no password? (This design assumes the
   former; a password-free account rests entirely on the recovery key and the passkey providers.)
2. Should whsp keep passkeys that can't give PRF (Dashlane, Microsoft's manager) as sign-in only, at the cost of the "signed in
   but locked" state of option A? The proposal is no.
3. Should recovery delete every passkey (proposed), and should a password change offer to?
4. May a fresh passkey assertion stand in for the password when deleting the account or approving `whsp login`?
5. On Android: is the screen-lock PIN allowed as well as biometrics, and should the app lock itself after time in the background?
6. Self-hosters and the Android app: publish an `assetlinks.json` for self-hosted relays to copy, or keep app passkeys to whsp.dev?
7. Store the AAGUID (shows "iCloud Keychain" beside a passkey) or keep it off the server (proposed)?
