# whsp Protocol Specification (v1)

`whsp` separates **transport routing** from **message confidentiality**: the relay server routes opaque envelopes by derived topic IDs and never sees plaintext notifications, topic names, encryption keys, or vault contents. The one exception is a webhook topic (§1), whose messages the server seals as they arrive.

---

## 1. Keys & Topic Identity

A recipient creates an asymmetric topic keypair on-device (`ECDH` over NIST `P-256`):

| Artifact | Prefix / Derivation | Role | Held By |
| :--- | :--- | :--- | :--- |
| **Public key** | `whsp_pub_<base64url(rawPub)>` (`65 B` uncompressed `P-256` point `0x04 \|\| X \|\| Y`) | Encrypts notifications (write-only) | Publishers (CI, servers, scripts) |
| **Secret key** | `whsp_sec_<base64url(v1 \|\| u16(65) \|\| rawPub \|\| u16(32) \|\| rawPriv)>` (`102 B`) | Decrypts notifications + derives `topic_id` | Subscribers (CLI, Web Vault, Mobile) |
| **Topic ID** | `base64url(SHA-256("whsp-topic-v1:" \|\| rawPub)[0..15])` (`22` chars) | Blind routing key on the relay | Relay + Publishers + Subscribers |

- Every topic belongs to an account: the client that makes the keypair registers its `topic_id` (§4, Topic Routes) before the
  topic is used, and the relay carries nothing for a `topic_id` no account holds. The keys never reach the server.
- Giving a server or GitHub Action the public key lets it **publish** alerts, with no account session, without ever being able to
  **read** past or future messages on the channel. Giving a machine the secret key lets it read the one topic, likewise.
- Deriving `topic_id` via domain-separated `SHA-256` ensures the server never observes human topic labels (like `prod-db-alerts`).

A topic receives messages one of two ways, its **kind**, chosen when it is registered (§4, Topic Routes) and fixed for its life:

| Kind | How a message arrives | Who seals it |
| :--- | :--- | :--- |
| `sealed` | A `PublishEnvelope` to `POST /v1/topics/{topicId}` (§3) | The sender, with the publish key (§2): the server only ever holds ciphertext |
| `webhook` | JSON or plain text to `POST /v1/hook/{token}` ([Webhooks](#webhooks)), from anything that can call a URL | The server, on arrival, with the topic's public key: the same `v1` sealed box (§2), with `"via": "webhook"` in the payload. It keeps no plain copy and logs none of it |

A webhook topic's token is `whsp_hook_` + Base64URL (no padding) of `32` random bytes (43 characters), made by the client, which
saves it in the vault (§4) before it tells the server, so a failed call never loses a URL and every device can show the topic's URL,
`<server>/v1/hook/<token>`. The server keeps only `SHA-256(token)` and shows the account its token hash, Base64URL (no padding) of
`SHA-256` of the token's UTF-8 bytes: `whsp_hook_AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8` (bytes `0` to `31`) hashes to
`_3Ud1-gUaIjiIb6hl3rYTrRB1ePPzFmRcsOgR0aCXeE`. Whoever holds the URL can post to the topic, like a publish key: a new token (§4)
stops the old one at once. A webhook topic takes
no sealed envelopes (`409 wrong_topic_kind`), and a sealed topic has no URL. Its secret key reads it as any topic's does.

---

## 2. Sealed-Box Encryption (`v1`)

For every published `NotificationPayload`:

1. Publisher generates a fresh ephemeral `P-256` keypair `(ephPriv, ephPub)`.
2. Compute `sharedSecret = ECDH(ephPriv, recipientPub)`.
3. Derive a 256-bit content key using `HKDF-SHA256`:
   - `salt = recipientRawPub` (`65 B`)
   - `info = "whsp-v1:" || topicId || ":" || ephRawPub`
   - `okm = 32 bytes`
4. Serialize `NotificationPayload` (`title`, `body`, `priority`, `tags`, `click_url`, `actions[]`, `sent_at_ms`, `via`) as compact UTF-8 JSON. Each action item contains `{ "label": string, "url": string }` (up to 3 actions recommended).
   `via` is `"webhook"` when the server sealed the payload on arrival at a webhook topic (§1), and absent when the sender sealed it; a client may say how a message came by it, and one that doesn't know it ignores it.
   New payload features (attachments, say) come as optional fields, which a client that doesn't know them ignores: it shows the fields it knows and never refuses the message. A change an older client can't safely ignore bumps the envelope `version` (the first byte below) instead. The vault follows the same rule through its unknown fields (§4). `unknown_payload_vector` (§7) checks it.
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
| `GET /.well-known/apple-app-site-association` | The iOS apps this domain's passwords may be filled in | `{"webcredentials":{"apps":["TEAMID.bundle.id",…]}}` from `WHSP_APPLE_APP_IDS` (§6), as JSON; `404 not_found` when unset |
| `GET /.well-known/assetlinks.json` | The Android apps this domain's logins are shared with | Digital Asset Links: one `delegate_permission/common.get_login_creds` statement per package, with every certificate fingerprint `WHSP_ANDROID_APPS` (§6) gives it; `404 not_found` when unset |
| `GET /v1/config` | Deployment capabilities | Returns `{"version":1,"allow_signup":bool,"turnstile_site_key":string\|null,"web_push_key":string,"max_topic_count":int,"max_device_count":int\|null,"max_daily_message_count":int\|null,"max_ttl_seconds":int,"min_versions":{"android":string\|null,"ios":string\|null,"cli":string\|null,"bridge":string\|null},"upgrade_monthly_url":string,"upgrade_yearly_url":string}`: `web_push_key` is the server's VAPID public key (§4, Push), the `applicationServerKey` a browser subscribes with. The `max_` fields are the free plan's caps, every account's on a server that sells nothing (§6, [Plans](#plans)); a signed-in client reads its own from `GET /v1/account`: topics registered, devices getting push (`null`: no cap), messages its topics take in a UTC day (`null`: no cap), and the longest a message is kept. A client shows them and offers lifetimes up to `max_ttl_seconds`; the server enforces them whatever a client offers. `min_versions` is the oldest version of each platform's client the server takes, `null` where it has none ([Client versions](#client-versions)); absent from an older server, it has none. `upgrade_monthly_url` and `upgrade_yearly_url` are where to buy Pro, absent on a server that sells nothing ([Plans](#plans)) |
| `POST /v1/topics/{topicId}` | Publish opaque `PublishEnvelope` | Rejects a topic no account registered (`404 unknown_topic`), a webhook topic (`409 wrong_topic_kind`), `> 64 KB` ciphertext or a body over `68 KB` (`413`) or malformed `topicId` (`400`); responds `202 Accepted` with assigned `RelayMessage`, whose `expires_at_ms` is when it runs out by the server's clock. `ttl_seconds` (absent: `259200`, 3 d) is at least `3600` (1 h), under that `400 bad_ttl`; one over the server's longest (`max_ttl_seconds`, `604800` or 7 d unless `WHSP_MAX_TTL` changes it) is shortened to it, which `expires_at_ms` shows: a sender holding only a publish key can't know the server's longest. Each message counts against the day of the account holding the topic: past `max_daily_message_count` it's `403 daily_limit`, stored nowhere; to a paused topic ([Plans](#plans)) it's `403 topic_disabled`, likewise. Each topic keeps its newest `200` messages: one pushed out is a removal (Live events) |
| `POST /v1/hook/{token}` | Post to a webhook topic | No session: the token is the credential. `PUT`, the path with a trailing `/`, and the path with one more segment (`/v1/hook/{token}/{topic}`, the segment ignored) are the same: an ntfy setting asks for a server and a topic, and given the URL as the server and any word as the topic, some tools post to the server and some to server + `/` + topic. The body is JSON or text ([Webhooks](#webhooks)); the server seals it with the topic's public key and stores it exactly as a sealed publish, so the ciphertext cap, `ttl_seconds` (from the JSON; absent, `259200`), `bad_ttl`, `daily_limit`, `topic_disabled`, the `200`-message cap, sync, live events and push all apply as above. `200 OK` with `{"id":"…","expires_at_ms":…}`: the stored message's id and when it runs out (a `ttl_seconds` over `max_ttl_seconds` shows here shortened), and nothing else of it. An unknown or replaced token is `404 unknown_topic`; a body over `32 KB` is `413 payload_too_large`; a body that doesn't fit is `400 bad_payload`. `?template=<name>` (a body up to `1 MB`) reads a service's own JSON ([Templates](#templates)), and such a URL takes `GET` with a body too; a name that isn't one is `400 bad_template` |
| `GET /v1/topics/{topicId}/messages?since=<id>` | Fetch recent opaque messages | Returns stored non-expired `RelayMessage[]` after optional `since` cursor (an unknown cursor replays everything still stored) |
| `DELETE /v1/topics/{topicId}/messages/{id}` | Delete opaque message | Bearer of the account holding the topic; `204`, `404 not_found` if no such message, `404 unknown_topic` if the account doesn't hold the topic |
| `WS /v1/topics/{topicId}/ws?since=<id>` | Follow one topic | No session. Replays the stored messages after `since`, then streams the topic's live events (below). A refused topic is accepted and closed at once with code `1008` and the error code as the reason (`bad_topic_id`, `unknown_topic`); so is a topic unregistered while followed |
| `WS /v1/account/ws` | Follow many topics on one connection | The client's first frame names the account and its topics (below); the server replays each topic's stored messages and then streams their live events. With `since`, it follows the whole account by its numbered changes instead ([Sync](#sync)) |
| `GET /v1/account/sync?since=<seq>&limit=<n>` | An account's changes since a cursor | Bearer. One page of new messages and removals across the account's topics, oldest first, with the next cursor and `more` ([Sync](#sync)) |
| `GET /v1/account/messages?before=<seq>&limit=<n>&topic=<id>&min_priority=<p>` | An account's stored messages, a page at a time | Bearer. Newest first, with `more` and the account's current cursor ([History](#history)) |

Publishing, reading and subscribing need no session: holding a topic's public or secret key is what lets a machine use it. They do
need the topic to be registered to an account; anything else is `404 unknown_topic`.

### Live events

The server decides what exists. Whenever it removes a message (its `ttl_seconds` ran out, a client deleted it, or the topic's cap
pushed it out) it tells every connection following that topic. A message's time to live is how long it exists, everywhere: each
one says when it runs out (`expires_at_ms`, by the server's clock), and a client that keeps messages stops showing one at that
moment, connected or not, then deletes it from its storage ([Sync](#sync), Expiry on the client). Everything else comes only from
the server: deletes, the cap, and topics leaving the account. Every frame either way is a JSON text frame whose `type` says what
it is:

| `type` | Fields | Meaning |
| :--- | :--- | :--- |
| `message` | the `RelayMessage` fields | A stored message: replayed on subscribing, or new |
| `removed` | `id`, `topic_id` | The server no longer holds this message; drop it |
| `synced` | `topic_id`, or `seq` | (account socket) Everything stored for this topic has been sent; what follows is live. Following the account, `seq` instead: the replay is over, up to that change ([Sync](#sync)) |
| `topic_removed` | `topic_id`, `seq` | (account socket following the account, and sync) The topic left the account: drop all its messages |
| `error` | `topic_id`, `error`, `message` | (account socket) This topic is refused or gone: `bad_topic_id`, `unknown_topic`. The others go on |
| `pong` | none | (account socket) The answer to the client's `ping`, sent after whatever the connection already had waiting |

```json
{"type":"message","id":"…","topic_id":"…","version":1,"ciphertext":"…","created_at_ms":1767225600000,"priority":3,"expires_at_ms":1767484800000}
{"type":"removed","id":"…","topic_id":"…"}
```

A client skips a `type` it doesn't know, so new events can be added without breaking it.

On `WS /v1/account/ws` the client sends, first and whenever its topics change, a subscribe frame for up to `100` topics:

```json
{"type":"subscribe","token":"whsp_tok_…","topic_ids":["…","…"]}
```

The token is the account's bearer token, sent in the frame because a browser can't set headers on a WebSocket. For the same reason
a browser may add `"client": "web/1.3.0"`, its `Whsp-Client` ([Client versions](#client-versions)), which the server checks first.
Each topic must be
held by that account. Subscribing again to a topic already followed replays it again (ending in `synced`); a topic left out of a
later frame keeps streaming until the connection closes. A topic unregistered while followed sends its `error` event.

A browser never sees WebSocket pings, so a connection that died without closing (a laptop waking, a proxy dropping it quietly) looks
open to it. The client may send a heartbeat at any time, before subscribing too, and the server answers each with `pong`:

```json
{"type":"ping"}
```

The web app pings every `30 s`, and when no frame at all comes back within `10 s` of one (any frame counts: a `pong` waits behind
what was already on its way) it drops the connection and reconnects. When its tab becomes visible and nothing has arrived for `10 s`,
it pings at once rather than waiting for the next beat. The server never requires pings: a client that sends none (the CLI) keeps
its connection.

The server closes a connection with:

| Code | Reason | When |
| :--- | :--- | :--- |
| `1008` | `bad_topic_id`, `unknown_topic` | (topic socket) The topic is refused, or unregistered while followed |
| `1008` | `invalid_token` | (account socket) The token in a subscribe frame isn't a live session, or its session was revoked while connected (logout, recovery, an expired pairing): every connection the token opened closes at once, sending nothing more |
| `1008` | `bad_request` | (account socket) A frame that is neither a subscribe nor a ping frame, more than `100` topics, a negative `since`, or a frame naming topics on a connection that follows its account |
| `1008` | `cursor_expired` | (account socket) `since` is a cursor the server can't serve ([Sync](#sync)) |
| `1008` | `update_required` | (both) The client is under its platform's minimum ([Client versions](#client-versions)) |
| `1013` | `server_busy` | The client fell too far behind (`256` deliveries waiting; a replay counts as one) |

A client that gets `invalid_token` is signed out: it drops what it holds and doesn't reconnect. After any other drop it reloads what
is stored (it replays on subscribing) before it trusts its screen again: whatever was removed while it was away is simply missing
from the replay. A client following its account reconnects with its cursor instead, and gets only what changed. The server sends
WebSocket pings every `30 s`.

### Sync

A client that keeps what it has seen (the phone's cache, the web's IndexedDB) asks only for what changed since then. Each account
numbers its changes: a stored message takes the account's next number, its `seq`, and so does each removal (a delete, the topic's
cap pushing one out, an expiry) and each topic the account unregisters. Numbers only go up and belong to one account, so they say
nothing about other accounts; a topic's own routes never show them, so a topic id tells nothing about the account's other topics.
A client's **cursor** is the `seq` of the last change it applied (`0` on an account with none).

`GET /v1/account/sync?since=<seq>&limit=<n>` (Bearer) answers one page:

```json
{"changes":[{"type":"message","id":"…","topic_id":"…","version":1,"ciphertext":"…","created_at_ms":1767225600000,"priority":3,"seq":42,
              "expires_at_ms":1767484800000},
            {"type":"removed","id":"…","topic_id":"…","seq":43},{"type":"topic_removed","topic_id":"…","seq":44}],
 "cursor":44,"more":false}
```

- `changes` are the account's changes after `since`, oldest first, at most `limit` (`200` when absent, clamped to `1`–`500`):
  `message` (stored, and still held), `removed` (drop this message) and `topic_removed` (drop every message of the topic). Applied in
  order they leave exactly what the server holds. A message stored and removed since the cursor comes only as its `removed`, and
  a removal may name a message the client never had: it skips it. A message of a topic after its `topic_removed` belongs to the
  topic registered again.
- `cursor` is what the client saves once it has applied the page. With `more: true` there are further changes: it asks again from
  `cursor` straight away. Changes made between pages come in a later page, never twice and never missed.
- **Topics** are the account's own on the server; the client sends no list. A topic registered since the cursor needs nothing of
  its own: it held no messages when registered, so every message it has is numbered after that and comes in the delta. A message
  of a topic the client's copy of the vault doesn't have means the vault changed: it fetches the vault again.
- A topic in the vault that the account no longer holds on the server (an older client, a registration lost) is registered
  again. A client suspects one from a `GET /v1/account/topics` listing (as it unlocks, and after `410 cursor_expired`) that lacks
  a topic in the vault as it stood before the list was asked for, and from a `topic_removed`, a filtered page answered
  `404 unknown_topic` or a publish answered `unknown_topic`. It fetches the vault again first, and registers only a topic the
  fresh vault still holds: every client takes a topic out of the vault before it unregisters it, so a deletion on another device
  is never put back. A sealed topic is sent as `PUT /v1/account/topics/{topicId}`, a webhook topic with its token (§4). One the
  server refuses (`403 topic_limit`, `409 topic_taken`, `409 wrong_topic_kind`) takes no messages, and the client says so until
  it's deleted; a fetch or a registration that gets no answer changes nothing.
- Each removal leaves a **tombstone** (which message or topic, and when), kept for the server's longest lifetime (`WHSP_MAX_TTL`,
  `7 d` unless changed), after which anything it removed would have expired anyway. A cursor from before the oldest tombstone
  kept, or past the account's newest change (another server's, or from before a server's database was replaced), is
  `410 cursor_expired`: the client drops what it holds and starts over.
- `since` missing or not a whole number from `0`, or `limit` not a whole number, is `400 bad_request`.

On `WS /v1/account/ws`, a subscribe frame with `since` (and no `topic_ids`) follows the whole account, topics registered later
included, in place of any topics the connection followed:

```json
{"type":"subscribe","token":"whsp_tok_…","since":42}
```

The server replays the changes after `since`, as the sync route would page them, then sends `{"type":"synced","seq":<n>}`, `n` being
the account's newest change when the frame arrived, then streams every change as it happens, each with its `seq`: `message`,
`removed` and `topic_removed`. Between the replay and the live events nothing is missed or sent twice. A cursor the server can't
serve closes the connection with `1008 cursor_expired`, and so does one that runs out while it's replayed. A later frame with
`since` replays again from it; one naming topics closes with `1008 bad_request`, as their events would come twice. After a drop,
`1013 server_busy` included, the client reconnects with the cursor of the last change it applied.

**Expiry on the client.** A client that keeps messages enforces their `expires_at_ms` itself, so one disappears on time with no
connection, as it would online:

- **Now is the server's.** A device's clock can be wrong, so the client doesn't trust it alone: every response carries the
  server's `Date` ([Errors](#errors)), and the client keeps the difference between that (the middle of the second it names) and
  its own clock when the response came, kept with its messages so it holds offline and after a restart. Its now is its own clock
  plus that offset (the device's own until a first response).
- **Hidden when due.** A message whose `expires_at_ms` is at or before now is no longer shown: not in a list, a count, a search
  or an unread badge. The client wakes for the next one due, not on a fixed poll, and again when it comes back to the
  foreground.
- **Deleted when sure.** It's deleted from storage when the server removes it (a `removed`, live or in a delta), or, while the
  client isn't connected, once it has been due for `24 h`, whichever comes first. Connected, the clock deletes nothing: the
  server's removal is on its way, and the offset, measured only on HTTP responses, may be stale if the device's clock jumped since.
  A clock put forward after the last response hides messages early, but deletes none the server still holds unless it's more than
  a day out while offline; a message hidden too early shows again on the next start once the offset is right.
- A message without `expires_at_ms` (cached before the field, or from an older server) goes only when the server removes it.

### History

A client never needs the whole history at once: it reads the newest page, and older ones as the reader scrolls.
`GET /v1/account/messages?before=<seq>&limit=<n>&topic=<id>&min_priority=<p>` (Bearer) answers one page:

```json
{"messages":[{"type":"message","id":"…","topic_id":"…","version":1,"ciphertext":"…","created_at_ms":1767225600000,"priority":3,"seq":42,
               "expires_at_ms":1767484800000}],
 "cursor":44,"more":true}
```

- `messages` are the account's stored messages numbered below `before` (the newest when absent), newest first, at most `limit`
  (`50` when absent, clamped to `1`–`200`). The next older page is asked for with `before` set to the last message's `seq`, so
  messages arriving or going between pages never shift one: what arrived is newer than the first page, and what went is missing.
- `more` says whether older messages are left.
- `topic` keeps one topic's messages (one the account holds: another is `404 unknown_topic`, a malformed one `400 bad_topic_id`);
  `min_priority` (clamped to `1`–`5`) those of that priority and above. The server sees both, so a filtered list pages the same way.
- `cursor` is the account's newest change when the page was read ([Sync](#sync)). A new client asks for the first page and gets
  the cursor with it: deltas from that cursor carry on from the page, so it never fetches the whole history up front.
- `before` not a whole number from `0`, or `limit` or `min_priority` not a whole number, is `400 bad_request`.

Sync and history answers are gzipped (`Content-Encoding: gzip`) when the request's `Accept-Encoding` takes gzip and the answer is
`1 KB` or more; both always say `Vary: Accept-Encoding`. A browser asks for gzip and unpacks it on its own. The account socket's
replay isn't compressed.

### Webhooks

`POST /v1/hook/{token}` takes one documented shape, and ntfy's dialect of it, so the tools that send to ntfy send here too. The
body is JSON when its `Content-Type` is `application/json` (parameters such as `charset` aside), or when the type is anything else
but `text/plain`, or absent, and the body, trimmed, parses as a JSON object: `curl -d '{"title": "…"}' <url>` works without a
header, though curl labels it a form. A leading UTF-8 byte order mark is dropped. `text/plain` is never parsed, so a sender can
send text that starts with `{`. Of the query string only `template` is read ([Templates](#templates)): query strings end up in
proxies' access logs, so a message's words never go there, and a template's name says nothing of them.

- **JSON** uses the sealed payload's field names (§2):

  ```json
  {
    "title": "Front door opened",
    "body": "Opened at 21:04, nobody home",
    "priority": 4,
    "tags": ["door"],
    "click_url": "https://ha.example.com/door",
    "actions": [{ "label": "Open camera", "url": "https://ha.example.com/cam" }],
    "ttl_seconds": 86400
  }
  ```

  ntfy's names are read too: `message` for `body` and `click` for `click_url` (ours win when both are sent); of ntfy's actions
  (`{"action": "view", …}`) only a `view` is kept, others are dropped. A message needs a non-blank `title` or `body`, strings; a
  `title` alone is sealed with an empty `body`. The rest is optional: `priority` `1` to `5` (default `3`), as a number, a string,
  or ntfy's name (`min` `1`, `low` `2`, `default` `3`, `high` `4`, `max` and `urgent` `5`), `tags` a list of strings, `click_url`
  and each action's `url` an `https` or `http` URL, each action a non-blank `label`, at most `3` actions, `ttl_seconds` a whole
  number, read by the server like the sealed route's and not sealed. `null` reads as absent. A field of the wrong type, a value
  out of range, or JSON with neither `title` nor `body` is `400 bad_payload`, with a message naming the field. Fields the server
  doesn't know are ignored, so new ones can come without breaking older senders; `sent_at_ms` (the server's clock) and `via`
  (`"webhook"`) are the server's, and a sender's are ignored.
- **Plain text** (`text/plain`, or a body that isn't a JSON object): the whole body, less trailing line breaks, is the `body`.
  Bytes that aren't UTF-8, or a blank body with no `Title` or `Message` header, are `400 bad_payload`.
- **ntfy's headers**, for either form, fill in what the body doesn't say: `Title` (or `X-Title`, `t`), `Priority` (`X-Priority`,
  `prio`, `p`), `Tags` (`X-Tags`, `Tag`, `ta`; comma-separated), `Click` (`X-Click`) and `Message` (`X-Message`, `m`; the text
  when the body is empty). Names are case-insensitive; a value may be RFC 2047-encoded (`=?UTF-8?B?…?=`), and raw UTF-8 is read
  as UTF-8. An `X-Priority` (`prio`, `p`) or `Click` that doesn't fit is `400 bad_payload` naming the header; a bare `Priority` that
  isn't ntfy's is ignored, since it's HTTP's too (RFC 9218: browsers send `Priority: u=3, i`). Other headers (`Actions`, `Delay`…)
  are not read.

#### Templates

A service that posts a fixed JSON of its own, with no field for a title or a text, is named on the URL instead:
`<server>/v1/hook/<token>?template=<name>` (case ignored). The body is then that service's JSON, whatever its `Content-Type`
says (none at all is fine), or a form whose `payload` field holds it (GitHub's form setting); ntfy's headers aren't read. Anything
else is `400 bad_payload`, and a name that isn't below is `400 bad_template`. Such a URL takes `GET` with a body as well, as Diun
sends by default; without a template, `GET` is `404 not_found`, so a link preview fetching the URL reaches nothing. The body may be
up to `1 MB` (a service's JSON repeats much more than its message: GitHub's carries the repository whole), not `32 KB`. A template
never refuses a JSON object: one it doesn't recognise (a service's test, an event it doesn't know) becomes a message titled with the
service's name, holding the JSON as it came (from a form, the JSON alone). The words are the service's own
(its event names, states and fields: `[FIRING:2]`, `Download`, `has been updated`), joined by `·`, with none of the server's to
translate; a list past 10 ends `+n`. A title is cut at 200 characters and a body at 4000.

| Name | Service | Reads |
| :--- | :--- | :--- |
| `github` | A GitHub repository's or organisation's webhook (either content type) | The event from the `X-GitHub-Event` header; the title is the repository and what the event is about (`Codertocat/Hello-World · master`, `· #2 merged`, `· CI failure`). A push lists its commits and links the comparison; a pull request, issue, comment or release gives its title, linked; a workflow run or check suite its conclusion, `4` for a failure and `2` for a cancelled one. A ping is `2`. Without the header the JSON comes as it was sent |
| `grafana` | Grafana's alerting webhook contact point (11 and later, and the flat alert of Grafana before 11) | As `alertmanager`, and the first alert's panel or dashboard as the link, falling back to its rule |
| `alertmanager` | Prometheus Alertmanager's `webhook_config` | `[FIRING:n]` or `[RESOLVED:n]` and the alert's name (the receiver's for alerts of several names); each alert's summary, else its description; priority from the `severity` label (`critical` or `page` `5`, `info` or `none` `3`, another or none `4`), `2` once resolved, and the severity as a tag. One alert's `runbook_url` and silence link are actions |
| `servarr` | The Webhook connection of Sonarr, Radarr, Lidarr, Readarr and Prowlarr | The instance's name and the event type (`Sonarr · Download`, `Radarr · Health · warning`); the series, movie, artist or author with the episode, then the quality and indexer, a health check's message or an update's versions. A health error is `5`, a warning or a download needing a hand `4`, a test, rename or health restored `2`; the link is the health check's wiki page, else the instance's application URL |
| `diun` | Diun's webhook notifier | `<image> is available` or `<image> has been updated`, as Diun words it; the host, provider, platform and container; the image's page on its registry |
| `netdata` | Netdata Cloud's webhook | An alert as `[CRITICAL]`, `[WARNING]` or `[CLEAR]` and its name, `5`, `4` or `2`, linked to the alert; a node that became unreachable or reachable, `5` or `2`. Its test, which carries a token to paste back into Netdata, comes as it was sent |

[protocol/webhook-cases.json](../protocol/webhook-cases.json) holds what bodies become and which are refused, templates' included;
`core`'s `WebhookPayload` passes it.

### Client versions

Every first-party client names itself on every request and on both WebSocket handshakes:

```
Whsp-Client: <platform>/<version>
```

`<platform>` is `android`, `ios`, `cli`, `bridge` (`whsp bridge`: the CLI's binary, released as an image on its own schedule)
or `web`; `<version>` is `whsp.version`, `major.minor.patch` with no suffix, the one About and `whsp --version` show
(`android/1.3.0`, `cli/1.3.0`). The iOS notification extension sends `ios/` with the app's version. Versions compare part by
part as numbers (`1.10.0` is newer than `1.9.3`). A header the server can't read counts as absent; it's never refused for its
shape. It's a convenience, not a credential: a client can claim any version.

A browser can't set headers on a WebSocket's handshake, so the web names itself in the account socket's subscribe frames instead,
as `"client": "web/1.3.0"` (Live events), read like the header. A header on the handshake wins where there is one.

The server holds each platform to its minimum, `WHSP_MIN_<PLATFORM>_VERSION` (§6; unset, none). It checks every `/v1` route and
both sockets, including the key routes (`POST /v1/topics/{topicId}`, `GET .../messages`, `WS /v1/topics/{topicId}/ws`) and the
routes that make a session (`/v1/auth/*`, sign-up, recovery, pairing), so an outdated app is told before anyone types a password.
It never checks `GET /health`, `/.well-known/*`, `GET /v1/config` (an outdated client must still read why),
`POST /v1/hook/{token}` (its callers are other people's apps), CORS preflights or the web's files.

A client under its platform's minimum is refused with `426 update_required`:

```json
{"error":"update_required","message":"This version of whsp is too old for this server. Update to 1.3.0 or later: https://whsp.dev/update","platform":"android","min_version":"1.3.0"}
```

`message` names the version and `https://whsp.dev/update`, the page with each platform's way to update. There's
no `Upgrade` header, which RFC 9110 asks a `426` to carry: there's no protocol to switch to, and clients go by `error`. A socket is
accepted and then closed with `1008` and `update_required` as the reason, the account socket at once for a header and at the
subscribe frame for a frame's `client`, before its token is read.

A socket is checked only when it opens. Raising a minimum takes a restart, which closes every socket, so each is checked again
as it reconnects.

A request that names no client (someone's own code) isn't checked: every whsp client names itself.

An app reads `/v1/config`'s `min_versions` at launch, before anyone signs in, and asks to be updated when its own version is
under its platform's (the web has none: the server serves the current web). The server's log names the platform and version of
each client it refuses, nothing else about the request.

### Errors

Every refusal, on every route, is `{"error": "<code>", "message": "<for people>"}`. A client acts on `error`, a stable
`snake_case` code; `message` is a sentence that may change. A `*_limit` refusal adds `"limit": <n>`, the cap it reached, for a client
to name. Codes come in families: `bad_*` (`400`) is input unusable as sent,
`invalid_*` (`401`) credentials, keys or tokens the server doesn't recognise, `*_limit` (`403`) a cap reached (`topic_limit`); the rest
are named. A client that meets a code it doesn't know goes by the status.

Every response carries an `X-Request-Id`: the one the request sent when it is 1 to 64 of `A-Z a-z 0-9 . _ -`, otherwise one the
server makes. A `500` quotes it in `message`, and the server's log line for the failure carries it, so a report can be matched.
Every response also carries `Date`, the server's time when it answered (to the second), which clients measure their clock's offset
by ([Sync](#sync), Expiry on the client); a browser on another origin can read both.

| Status | Code | When |
| :--- | :--- | :--- |
| 400 | `bad_request` | The body isn't the JSON the route takes (malformed, a missing field, a wrong type), a query parameter isn't the whole number it should be (`since`, `before`, `limit`, `min_priority`), `muted_topic_ids` holds over `100` ids, or a device registration carries another platform's fields (`push_keys` or `apns_environment` without `ios`, `web_push_keys` with `ios`) |
| 400 | `bad_topic_id` | `{topicId}` isn't a topic id, or `muted_topic_ids` holds one that isn't |
| 400 | `bad_version` | `PublishEnvelope.version` isn't `1` |
| 400 | `bad_ciphertext` | `PublishEnvelope.ciphertext` is empty |
| 400 | `bad_email` | `email` isn't an address, or is over 254 characters |
| 400 | `bad_key` | A key doesn't decode to its size: `auth_key`, `recovery_auth_key` and their `new_` forms `32 B`, wrapped keys `60 B`, `cli_public_key` a `65 B` P-256 point after `whsp_pair_pub_`; or a webhook topic's `public_key` isn't a `whsp_pub_` key, a point on P-256, whose topic id is `{topicId}` |
| 400 | `bad_vault` | `encrypted_vault` isn't a Base64URL AES-GCM blob |
| 400 | `bad_bundle` | `sealed_bundle` isn't a sealed pairing bundle |
| 400 | `bad_device` | A device registration: `{deviceId}` isn't 8 to 64 of `A-Z a-z 0-9 _ -`, `platform` isn't `android`, `ios` or `web`, `push_token` is empty, over 4096 characters or has spaces, `sealed_name` isn't Base64URL of 29 to 328 bytes; for `web`, `push_token` isn't an `https` endpoint of a known push service or `web_push_keys` is missing or unusable; for `ios`, `push_token` isn't 16 to 200 bytes as lower-case hex, or `push_keys` or `apns_environment` is missing or unusable; for `android`, `web_push_keys` is given |
| 400 | `bad_webhook_token` | A `webhook_token` that isn't `whsp_hook_` and 32 bytes in Base64URL (§1) |
| 400 | `bad_payload` | A webhook body that doesn't fit ([Webhooks](#webhooks)): a field of the wrong type or out of range, JSON with neither `title` nor `body`, a blank body, or bytes that aren't UTF-8. The message names the field |
| 400 | `bad_template` | A webhook URL's `?template=` that names no template ([Templates](#templates)); the message lists the names |
| 400 | `bad_ttl` | `ttl_seconds` is under `3600` (1 h); a longer one than the server keeps, however large, is shortened, not refused |
| 401 | `invalid_token` | The Bearer token is missing, unknown or revoked |
| 401 | `invalid_credentials` | Login: no account has this email and `auth_key` (the same message whether or not the email exists). Deleting an account: `auth_key` isn't the account's (the session stays) |
| 401 | `invalid_recovery_key` | Recovery: no account has this email and `recovery_auth_key` (likewise) |
| 401 | `invalid_signature` | `POST /v1/stripe/webhook` without Stripe's signature over these exact bytes, made within 5 minutes ([Plans](#plans)) |
| 403 | `signup_closed` | Sign-up is off on this server (`allow_signup: false`) |
| 403 | `captcha_failed` | The Turnstile token is missing, made up, reused or expired |
| 403 | `topic_limit` | Registering past `max_topic_count` topics on one account (`100` unless `WHSP_MAX_TOPICS` lowers it) |
| 403 | `device_limit` | Registering past `max_device_count` devices on one account (`20` unless `WHSP_MAX_DEVICES` changes it); `limit` is that count |
| 403 | `topic_disabled` | Publishing (sealed or webhook) to a paused topic: the account holds more topics than its plan's `max_topic_count`, and this one isn't among that many oldest ([Plans](#plans)); `limit` is the cap |
| 403 | `daily_limit` | Publishing past `max_daily_message_count` messages in a UTC day across one account's topics (`WHSP_DAILY_MESSAGES`); `Retry-After` gives the seconds until the next day starts |
| 404 | `not_found` | No such message, pairing (expired, collected or a wrong code), vault, device (on this account) or path |
| 404 | `unknown_topic` | No account holds this topic id, or (deleting) the caller's account doesn't |
| 405 | `method_not_allowed` | The path exists but not with this method; `Allow` lists the ones it takes |
| 409 | `email_taken` | Sign-up with an email that already has an account |
| 409 | `vault_conflict` | `expected_revision` is stale: fetch the vault, merge, retry; or a webhook token's `vault_revision` is: fetch the vault and send the token it holds |
| 409 | `topic_taken` | Registering a topic id another account holds |
| 409 | `webhook_token_differs` | Registering a webhook topic the account holds with another token: a new token goes to `POST .../webhook-token` |
| 409 | `webhook_token_taken` | A webhook token another topic has |
| 409 | `wrong_topic_kind` | A sealed envelope to a webhook topic, a webhook route for a sealed topic, or registering a topic the account holds with the other kind (§1) |
| 409 | `pairing_taken` | `mint-token` or `approve` on a pairing another call already minted or approved |
| 409 | `pairing_not_minted` | `approve` before this account called `mint-token` |
| 410 | `cursor_expired` | Sync: the cursor is older than the oldest tombstone kept, or newer than the account's newest change ([Sync](#sync)); start over |
| 413 | `payload_too_large` | A body over `2 MB`, a publish body over `68 KB`, a webhook body over `32 KB` (`1 MB` naming a template), `encrypted_vault` over `1 MB` or `ciphertext` over `64 KB` |
| 426 | `update_required` | A client under this server's minimum for its platform ([Client versions](#client-versions), §6); `min_version` names it, and `platform` the client's platform. Also the close reason for a socket |
| 429 | `rate_limited` | Too many requests from this address (§6); `Retry-After` gives the seconds to wait |
| 500 | `server_error` | Anything unexpected; the message carries only the request id |
| 503 | `captcha_unavailable` | Turnstile can't be reached: sign-up waits rather than skipping the check |
| 503 | `server_busy` | `1000` pairings are in progress, or no free pairing code was found: retry shortly. Also the close reason for a live connection that fell behind (Live events) |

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
    A client that changes the vault writes back every field it doesn't know as it read it (top level and per topic), so an older client never drops what a newer one added.
    A vault whose `version` is higher than the client knows (`1` today), or isn't a whole number, is **refused, and the client asks to be updated** (the apps' Update screen, the CLI's update line, a reload on the web): a newer whsp saved it. It never re-encrypts or saves that vault, so a newer client's data can't be damaged. A missing `version` is `1`.
    A topic's `muted` (default `false`) is a client-side preference: a client following all of an account's topics (`whsp sub` with no topic) leaves muted ones out. The server never sees it, and it doesn't stop delivery, nor a client that names the topic.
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
| `POST /v1/auth/logout` | Bearer | Revokes current session token and closes the account sockets it opened (`1008 invalid_token`) |
| `GET /v1/auth/me` | Bearer | Returns `{ account_id, email, created_at_ms }` |
| `GET /v1/account` | Bearer | The account and its plan ([Plans](#plans)): `{ account_id, email, created_at_ms, plan: "free"\|"pro", plan_ends_at_ms: int\|null, renews: bool, plan_granted: bool, max_topic_count, max_device_count, max_daily_message_count, max_ttl_seconds, topic_count, today_message_count, admin: bool }`. The `max_` fields are this account's caps (its plan's), in `GET /v1/config`'s form; `plan_ends_at_ms` is the end of the period paid for (`null`: never paid), and `renews` whether a live subscription pays for the next one; `plan_granted` is `true` when the server gives the account Pro without a payment ([Plans](#plans)). `today_message_count` counts the current UTC day as the daily cap does; `admin` is `true` only for `WHSP_ADMIN_EMAIL`'s account |
| `GET /v1/admin/accounts` | Bearer of `WHSP_ADMIN_EMAIL`'s account | Every account, oldest first: `{ "accounts": [{ id, email, created_at_ms, last_active_at_ms, plan, interval: "month"\|"year"\|null, plan_ends_at_ms, renews, plan_granted, stripe_customer_id, topic_count, device_count, day_message_count, week_message_count, month_message_count }], "totals": { account_count, pro_account_count, monthly_count, yearly_count, topic_count, device_count, day_message_count, week_message_count, month_message_count }, "unmatched_payments": [{ id, customer_id, amount_cents, currency, paid_at_ms, account_deleted }], "live_deleted_subscriptions": [{ id, customer_id }] }`: payments no account here has (none matched, or `account_deleted`: its account was deleted since), and subscriptions still billing whose account was deleted, for the admin to cancel in Stripe. The message counts cover the last 24 hours, 7 and 30 days, from hourly counts: never what a message said. Anyone else gets `404 not_found` |
| `POST /v1/stripe/webhook` | Stripe's signature | Only on a server that sells Pro ([Plans](#plans)); elsewhere `404` |
| `DELETE /v1/account` | Bearer | `{ auth_key }`, derived from the password again: deletes the account and everything it holds (vault, sessions, topics and their messages, tombstones; its payments and subscriptions are kept without it, for the admin), closes every account socket of its sessions (`1008 invalid_token`) and tells connections following its topics they're gone. `204`, or `401 invalid_credentials` for a wrong `auth_key` |
| `GET /v1/account/vault` | Bearer | Fetches latest `EncryptedVaultRecord` |
| `PUT /v1/account/vault` | Bearer | Updates vault with optimistic locking (`expected_revision`; `409 Conflict` if stale) |
| `GET /v1/account/topics` | Bearer | `200 {"topics":[{"topic_id":"...","kind":"sealed"},{"topic_id":"...","kind":"webhook","webhook_token_hash":"..."}]}`: every topic the account registered, oldest first, with its kind and, for a webhook topic, its token hash (§1), and `"disabled":true` on a paused topic ([Plans](#plans)), absent otherwise. Never a token or a key |
| `PUT /v1/account/topics/{topicId}` | Bearer | Registers a topic id to the account with its kind (§1): no body, or `{"kind":"sealed"}`, a sealed topic; `{"kind":"webhook","public_key":"whsp_pub_...","webhook_token":"whsp_hook_...","vault_revision":n}` a webhook topic, whose key must derive `{topicId}` (`400 bad_key`), with the token the client made and saved in the vault and the `revision` of the vault it read that token from. `201` (no body) when new, `204` when the account already holds it with that kind (and, for a webhook topic, that token, whatever `vault_revision` says), `409 wrong_topic_kind` when it holds it with the other kind, `409 webhook_token_differs` when it holds it with another token, `409 webhook_token_taken` when another topic has the token, `409 vault_conflict` when a new webhook topic's `vault_revision` isn't the vault's revision now, `409 topic_taken`, `403 topic_limit`, `400 bad_webhook_token`, `400 bad_request` without `vault_revision` |
| `POST /v1/account/topics/{topicId}/webhook-token` | Bearer | `{"webhook_token":"whsp_hook_...","vault_revision":n}`: makes the token the client made, and saved in the vault first, the topic's: `204`, and the old one stops at once. The token it has already is `204` too, whatever `vault_revision` says, so a client may send again whenever it isn't sure the server heard; the revision is checked only for a token that would change. `404 unknown_topic` if the account doesn't hold it, `409 wrong_topic_kind` for a sealed topic, `409 vault_conflict`, `409 webhook_token_taken`, `400 bad_webhook_token` |
| `DELETE /v1/account/topics/{topicId}` | Bearer | Unregisters a topic the account holds and deletes its stored messages: `204`, or `404 unknown_topic` |
| `POST /v1/auth/recover/challenge` | Public | Verifies `(email, recovery_auth_key)` and returns current `EncryptedVaultRecord` so client can unwrap `vault_data_key` locally |
| `POST /v1/auth/recover/complete` | Public | Verifies `(email, recovery_auth_key)` and atomically rotates password verifier, recovery key, wrapped keys, and revokes old sessions (closing their account sockets); returns `AuthSessionResponse` with a fresh token |

A client registers a new sealed topic before writing it into the vault, and removes a topic from the vault before unregistering it,
so every sealed topic in a vault is registered. A webhook topic goes the other way: its token is made by the client and written to the
vault first (as `kind: "webhook"` and `webhook_token`, both absent on a sealed topic; a client that doesn't know them shows a webhook
topic as sealed), then sent with the revision the save gave, and a new token is saved before it's sent the same way. A client that
finds a webhook topic in the vault that `GET /v1/account/topics` doesn't list, or listed with another token hash, sends the vault's
token again (`PUT`, or `POST .../webhook-token`) with the revision it read; a `409 vault_conflict` means another device saved the
vault meanwhile, so it reads it again first. The revision is what keeps a device holding an older vault from putting back a token
another device replaced. Registering an id the account already holds with the same kind succeeds, so a retry is safe. The
server learns which topic ids are whose and their kinds (never their names, nor any key but a webhook topic's public key).

Refusals are listed under [Errors](#errors). Wrapped keys must decode to exactly `60 B` (`iv(12) || key(32) || tag(16)`); `auth_key` and `recovery_auth_key` to exactly `32 B`.

### Devices

A phone that wants wake-ups while its app is closed registers itself (docs/MOBILE.md, decisions 2 and 3), and so does a browser
that wants notifications while no tab of the web app is open. `{deviceId}` is a random id the app makes once per install (the web
app once per browser), 8 to 64 of `A-Z a-z 0-9 _ -`; it names a device within its account only.

| Method / Route | Auth | Purpose |
| :--- | :--- | :--- |
| `GET /v1/account/devices` | Bearer | `200` `{ devices: [{ id, platform, sealed_name, created_at_ms, registered_at_ms, expires_at_ms }], max_device_count }`: the session's account's devices, most recently active first. Never a push token or key |
| `PUT /v1/account/devices/{deviceId}` | Bearer | `{ platform, push_token, sealed_name, muted_topic_ids, web_push_keys, push_keys, apns_environment }` registers the device to the session's account: `201` when new, `204` when it was there already, `403 device_limit` past `max_device_count` |
| `DELETE /v1/account/devices/{deviceId}` | Bearer | Removes a device of the session's account and signs it out: `204`, or `404 not_found` (another account's device id is as unknown as a made-up one) |

- `platform` is `android`, `ios` or `web`, `push_token` the push service's address for this install (FCM's Firebase
  installation id, the `onRegistered` value; FCM's registration tokens are deprecated and no longer taken) or, for a browser, its
  push subscription's `endpoint`, `sealed_name` what the person calls the device, sealed (below), and `muted_topic_ids` the topics
  it gets no wake-up for (at most `100`; absent is none). The account is the session's, never the body's.
- `sealed_name` is the device's name, 1 to 100 UTF-16 code units (a string's `length` in Kotlin and JavaScript) as UTF-8, sealed on the device with the vault data key before it's sent:
  `base64url(iv(12) ‖ AES-256-GCM(vault_data_key, name, aad = "whsp-device-name-v1:" ‖ deviceId) ‖ tag(16))`, 29 to 328 bytes.
  The associated data binds it to its device, so a name can't be moved onto another one. Only the account's devices can read it;
  the server stores it as sent and never sees a name. It may be absent (a device listed without a name); a `name` an older client
  sends is ignored and never stored.
- `GET /v1/account/devices` lists them for the person to see and remove: each one's `platform`, `sealed_name` (`null` when it has
  none), when it was first registered (`created_at_ms`), last registered again (`registered_at_ms`, when it was last active) and
  when the sweep deletes it unless it registers again (`expires_at_ms`), and `max_device_count`, the most the account may register
  (`null`: no cap). A client tells its own device by its id.
- A browser also sends `web_push_keys`, `{ p256dh, auth }` as `PushSubscription.toJSON()` gives them: its P-256 public key (65 bytes,
  uncompressed) and its 16-byte secret, Base64URL. An Android phone sends none. The endpoint must be `https`, on the default port, with no
  user, on a push service browsers use: `fcm.googleapis.com` (Chrome and the other Chromium browsers), `push.services.mozilla.com`
  (Firefox), `push.apple.com` (Safari) or `notify.windows.com` (Edge), or a subdomain of one. So a registration can't make the
  server post anywhere else, its own network least of all.
- An iPhone's `push_token` is its APNs device token as lower-case hex, 16 to 200 bytes of it (Apple fixes no length). It also
  sends `push_keys`, `{ p256dh, auth }` in a browser's format: a P-256 key pair and a 16-byte secret the app makes once per
  install, the private half kept in its keychain, for the server to encrypt its pushes to ([Push](#push)); and
  `apns_environment`, `production` (App Store and TestFlight builds) or `development` (builds signed for development), since
  Apple takes a token only at the service it came from. Both are required with `ios`: `400 bad_device` without them, or with
  keys or an environment that can't be used. With any other platform they are refused, as `web_push_keys` is with `ios`:
  `400 bad_request`.
- `PUT` is idempotent: it replaces what the device said before, its muted topics included. The app sends it after signing in, on
  every new push token (each `onRegistered` that brings a new id), and on starting at most once a day.
- A device is tied to the session that last registered it: signing out, the session being revoked (recovery, an expired
  pairing) and deleting the account remove it, with no call of its own.
- `DELETE` of the calling session's own device only unregisters it (a browser turning its notifications off). `DELETE` of another
  device also signs that device out: the session that registered it is revoked, with every device it registered, and its next
  call is `401`. A terminal's session registers no device, so it's never signed out this way.
- A push token belongs to one device. Registering a token another device holds, in any account, moves it: the other device is
  deleted, so a phone that changes account never gets the old account's wake-ups.
- A device not registered again for `60` days is deleted (the sweep, §6).

### Push

Each message stored wakes its account's devices: browsers through Web Push (RFC 8030) always, Android phones through the FCM HTTP
v1 API with `WHSP_FCM_CREDENTIALS` set, iPhones through the APNs provider API with the four `WHSP_APNS_` settings (§6). Without
its settings a platform's phones get nothing, and the device routes still work, so a self-hosted server runs unchanged.

- **What FCM gets:** a data-only message, `{"t":"sync"}`, sent to the device's installation id (`message.fid`): no topic, title,
  priority or ciphertext. The app wakes, syncs (§3) and shows the notifications itself. `android.collapse_key` is `sync` for every
  wake-up: a collapse key applies per device and a device belongs to one account, so the wake-ups a phone hasn't had yet collapse
  into one without Google learning which devices share an account. `android.priority` is `HIGH` for a message of priority `3` and
  above, `NORMAL` for `1` and `2`; `android.ttl` is the message's remaining lifetime, at most FCM's 28 days.
- **What a browser gets:** a push its push service can't read, encrypted for the subscription alone (RFC 8291, `aes128gcm`, a fresh
  key and salt each time) and padded so every body is `3072` bytes (4096 as Base64, the least a push service must take), whatever
  it holds. Inside is `{"message_count":n,"topic_id":"...","message":{...}}`: how many messages the burst held for this device, the
  newest one's topic, and that message as the relay stores it (`id`, `topic_id`, `version`, `ciphertext`, `created_at_ms`,
  `priority`, `expires_at_ms`: still sealed to its topic). A newest message too long to fit goes without `message`. The web app shows a notification
  with what it can open (docs/ARCHITECTURE.md, Security model 8). `Urgency` is `high` for priority `3` and above, `normal` below;
  `TTL` the remaining lifetime, at most 28 days; `Topic` is `whsp` for every push, so the ones a browser hasn't had yet replace each
  other.
- **What APNs gets:** iOS wakes no app reliably for an empty push, so an iPhone's is a visible alert that the app's notification
  extension rewrites on the phone before it shows. `POST /3/device/<push_token>` over HTTP/2 to `api.push.apple.com` for a
  device registered with `apns_environment: production`, `api.sandbox.push.apple.com` for `development`, with the body

  ```json
  {"aps":{"alert":{"loc-key":"push_placeholder"},"mutable-content":1,"interruption-level":"active","sound":"default"},"whsp":"<blob>"}
  ```

  `loc-key` names the app's own placeholder string ("New message"), shown only if the extension can't open the push.
  `interruption-level` is `passive` for a burst whose highest priority is `1`, `active` for `2` and `3`, `time-sensitive` for
  `4` and `5`; `sound` is there from priority `3` up and left out below. `whsp` is Base64URL, without padding, of what a
  browser gets: the same `{"message_count","topic_id","message"}` JSON, encrypted the same way (RFC 8291, `aes128gcm`, a fresh
  key and salt each time) for the `push_keys` the phone registered, whose private half never leaves it. Every blob is `2971`
  bytes, `3962` characters as Base64: the most for which the whole body stays within the `4096` bytes APNs takes, at its
  longest. The JSON inside is at most `2868` bytes; a newest message that would make it longer goes without `message`, and
  the app fetches it itself (§3). Apple learns that a phone got something, when, and a coarse priority, never what or how long.
  Headers:
  `apns-topic` is `WHSP_APNS_TOPIC`, `apns-push-type` `alert`, `apns-priority` `10` for priority `3` and above and `5` below,
  `apns-expiration` the UNIX second the wake-up's lifetime ends (at most 28 days on, as every wake-up's). There is no
  `apns-collapse-id`: it would replace a notification already showing on the phone.
- **APNs's provider token:** every request carries `authorization: bearer <JWT>`, signed ES256 with the team's APNs key
  (`WHSP_APNS_KEY`): header `{"alg":"ES256","kid":"<WHSP_APNS_KEY_ID>"}`, claims `{"iss":"<WHSP_APNS_TEAM_ID>","iat":<now>}`.
  Apple takes one for an hour and refuses a server that makes them more often than every 20 minutes, so one is kept and made
  again after `50 min`.
- **The server's key (VAPID, RFC 8292):** each web push carries `Authorization: vapid t=<JWT>, k=<public key>`, the JWT signed
  ES256 for the endpoint's origin, valid for 12 hours, naming `WHSP_PUSH_CONTACT` (§6). The key is made on first start and kept in
  the database; browsers subscribe with its public half (`web_push_key` in `GET /v1/config`), so a server that loses it loses
  every browser's subscription until each one subscribes again.
- **Who gets one:** every device of the account holding the topic, except a device whose `muted_topic_ids` holds it.
- **Bursts:** publishing only queues the wake-up and never waits on a push service, so a slow or failing one never fails a
  publish. The first message for an account opens a `1 s` window; each device then gets one wake-up for everything the window
  gathered (with the highest priority among its unmuted messages, living as long as the longest), or none if it muted every topic
  the burst touched.
- **Errors:** `404`, `UNREGISTERED`, `INVALID_ARGUMENT` (the message never changes, so it's the id) and `SENDER_ID_MISMATCH`
  delete the device, and so do a browser's push service's `404` and `410`, and APNs's `410` (`Unregistered`) and its `400` with
  reason `BadDeviceToken` or `DeviceTokenNotForTopic`. APNs answers `BadDeviceToken` to a token sent to the wrong one of its two
  services too, which is why a registration must say its `apns_environment` truthfully. A `401` from FCM gets a new access token
  and one more try; a `403` with reason `ExpiredProviderToken` from APNs gets a new provider token and one more try, unless the
  refused one is under 20 minutes old (a wrong clock, which a new token wouldn't fix). `429` and `5xx` (and a push service that can't be reached) are retried up to `5` times, waiting `1 s` doubled each time or
  the push service's `Retry-After` if longer, at most `10 min`, and never past the message's lifetime. Anything else drops that
  wake-up and keeps the device.
- **FCM's access token:** the service account's JWT, signed RS256 with its key, is exchanged at its `token_uri` and kept until `5 min`
  before it expires.

### Server Storage
- `auth_key` and `recovery_auth_key` are stored as `salt(16B)` + `SHA-256(salt || rawKey)`; session tokens (`whsp_tok_<base64url(32B)>`) as `SHA-256(token)`.
- Vaults, wrapped keys, messages and pairing bundles are stored exactly as the client sent them (ciphertext).
- Registered topics are stored as `(topic_id, account_id, created_at_ms, kind, public_key, webhook_token_hash)`: the last two are a
  webhook topic's only, its public key (which only seals) and `SHA-256(token)`.
- For the daily cap (§6, `WHSP_DAILY_MESSAGES`), each account keeps how many messages its topics took on one UTC day
  `(publish_day, publish_count)`; a count from an earlier day starts over.
- For plans ([Plans](#plans)), each Stripe subscription is kept as `(id, account_id, customer_id, status, cancelling, ended_at_ms,
  updated_at_ms, account_deleted)` and each payment Stripe reported once as `(id, account_id, kind, customer_id, subscription_id,
  payment_intent_id, interval, amount_cents, currency, paid_at_ms, period_end_ms, refund_charge_id, refunded_at_ms,
  account_deleted)`, with which invoice each payment intent paid `(payment_intent_id, invoice_id)`; never a card. Deleting an
  account keeps its payments and subscriptions, marked `account_deleted`. Each account's accepted messages are counted per hour
  `(account_id, hour, count)` for the admin, kept 30 days.
- For sync (§3), each message also carries its account and its number there; each account keeps its newest number and the newest
  one a pruned tombstone had; a removal is kept as a tombstone `(account_id, seq, topic_id, message_id or none for a whole topic,
  removed_at_ms)` for the longest lifetime any plan has.
- Devices are stored as `(account_id, id, session_token_hash, platform, push_token, created_at_ms, registered_at_ms,
  web_p256dh, web_auth, apns_environment, sealed_name)`, and each one's muted topic ids beside it. `web_p256dh` and `web_auth` are a
  browser's subscription keys or an iPhone's `push_keys`: the same two public values for the same encryption (RFC 8291), so
  they share the columns. `apns_environment` is an iPhone's only.
- The server's own keys as `(name, private_key, public_key, created_at_ms)`: `vapid`, which signs web pushes.

---

## 5. Zero-Knowledge Browser-to-CLI Device Pairing (`whsp login`)

To authenticate the CLI without retyping the master password or letting the server see `vault_data_key`:

1. CLI generates an ephemeral P-256 keypair:
   - `cliPublicKey = whsp_pair_pub_<base64url(rawPub65)>`
   - `cliPrivateKey = whsp_pair_sec_<base64url(0x01 || u16_be(65) || rawPub65 || u16_be(32) || rawPriv32)>` (102 B, same layout as `whsp_sec_...`; carrying `rawPub` means no client has to derive it from the scalar, and WebCrypto can import it directly as JWK `{ x, y, d }`)
2. CLI calls `POST /v1/auth/device/start` with `{ cli_public_key }` and receives `{ pairing_id, user_code: "XXXX-XXXX", expires_at_ms }`. The server ignores any other field: an older CLI also sends `device_name`, which it drops.
3. CLI prints `https://whsp.dev/app/pair?code=XXXX-XXXX#pub=<cliPublicKey>&name=<device_name>` (the fragment is never sent to the server; `name` is percent-encoded, at most 64 characters, and the browser drops control characters, so the server never learns the CLI's name). A link without `name` is shown as `whsp-cli`.
4. In the unlocked browser `/app/pair`:
   - Browser fetches `GET /v1/auth/device/lookup?code=XXXX-XXXX` and verifies `server.cli_public_key === window.location.hash #pub=` to detect MITM substitution. It shows the CLI's name from the fragment's `name`, never from the server.
   - Browser calls `POST /v1/auth/device/mint-token` (`Bearer` web token) to mint an isolated CLI Bearer token (`whsp_tok_...`).
   - Browser seals `DeviceBundlePayload = { account_id, email, token, vault_data_key }` to `cliPublicKey` bound to `user_code`:
     - Ephemeral ECDH P-256 + `HKDF-SHA256(salt = cliRawPub, info = "whsp-pair-v1:" || userCode || ":" || ephRawPub, len = 32)` + `AES-256-GCM(aad = "whsp-pair-v1:" || userCode)`.
     - Envelope: `0x01 || u16_be(len(ephRawPub)) || ephRawPub || iv(12B) || ciphertext || tag(16B)` (Base64URL).
   - Browser submits `POST /v1/auth/device/approve` with `{ user_code, sealed_bundle }`.
5. CLI polls `GET /v1/auth/device/poll?pairing_id=...&code=XXXX-XXXX` (single-read: server deletes the pairing row immediately once `sealed_bundle` is returned), opens the bundle locally with `cliPrivateKey`, and stores `{ server, account_id, email, device_name, token, vault_data_key }` in `$XDG_CONFIG_HOME/whsp/session.json`, else `~/.config/whsp/session.json` (`0600` in a `0700` directory). The server gives no poll interval; the CLI polls every `2 s`.

| Method / Route | Auth | Purpose |
| :--- | :--- | :--- |
| `POST /v1/auth/device/start` | Public | `{ cli_public_key }` → `201` `{ pairing_id, user_code, expires_at_ms }`; pairings live `10 min`; `503` past `1000` live pairings |
| `GET /v1/auth/device/lookup?code=` | Bearer | `DevicePairLookupResponse` (`status`: `pending` \| `approving` \| `approved`); `404` if unknown or expired. Codes match case- and dash-insensitively |
| `POST /v1/auth/device/mint-token` | Bearer | `{ user_code }` → `{ cli_session_token, cli_public_key, pairing_id }`; once per pairing (`409` after) |
| `POST /v1/auth/device/approve` | Bearer (same account that minted) | `{ user_code, sealed_bundle }` → `204`; `409` if not minted by this account |
| `GET /v1/auth/device/poll?pairing_id=&code=` | Public | `{ status: "pending" }` until approved, then `{ status: "approved", sealed_bundle }` exactly once; `404` if unknown, expired or already collected |

If a pairing expires after `mint-token` but before the CLI collects its bundle, the server revokes the minted session (and closes any
connection it opened).

---

## 6. Running `whsp-server`

| Variable | Default | Meaning |
| :--- | :--- | :--- |
| `WHSP_HOST` / `WHSP_PORT` (or `--host` / `--port`) | `127.0.0.1` / `8080` | Listen address |
| `WHSP_DATA_DIR` | `data` | Directory holding `whsp.db` (SQLite) |
| `WHSP_ALLOW_SIGNUP` | `true` | `false` closes sign-up (create your own account first on a private server) |
| `WHSP_TURNSTILE_SITE_KEY` + `WHSP_TURNSTILE_SECRET` | unset | Require a Cloudflare Turnstile pass on sign-up (set both or neither) |
| `WHSP_WEB_DIR` | unset | Serve a built `web/` from the same origin (`200.html` SPA fallback for `/app`, `/app/topics`, `/app/pair`) |
| `WHSP_CORS_ORIGINS` | unset | Comma-separated browser origins allowed to call the API cross-origin |
| `WHSP_MAX_TTL` | `7d` | The longest a message is kept, in hours or days (`24h`, `14d`), from `1h` to `30d`. A publisher asking for longer gets this; `GET /v1/config` says it as `max_ttl_seconds` |
| `WHSP_MAX_TOPICS` | `100` | The most topics one account registers, `1` to `100` (`max_topic_count`). An account already past a lowered cap keeps its topics, can't add more, and its topics past the cap are paused ([Plans](#plans)) |
| `WHSP_MAX_DEVICES` | `20` | The most devices and browsers one account registers for push, `1` to `100` (`max_device_count`), or `none` for no cap (`max_device_count` is `null`). Likewise for an account already past it |
| `WHSP_DAILY_MESSAGES` | unset | The most messages one account's topics take in a UTC day, `1` to `1000000` (`max_daily_message_count`); unset, no cap. Past it a publish is `403 daily_limit` until the next day (UTC) |
| `WHSP_STRIPE_WEBHOOK_SECRET` | unset | The Stripe webhook endpoint's `whsec_` secret: the server sells Pro ([Plans](#plans)). Unset, it sells nothing and every account has the four caps above, but for those `WHSP_PRO_EMAILS` and `WHSP_ADMIN_EMAIL` give Pro |
| `WHSP_STRIPE_MONTHLY_LINK`, `WHSP_STRIPE_YEARLY_LINK` | unset | The `https://` Stripe payment links for Pro by the month and by the year (`upgrade_monthly_url`, `upgrade_yearly_url`); they need `WHSP_STRIPE_WEBHOOK_SECRET` |
| `WHSP_PRO_MAX_TOPICS`, `WHSP_PRO_MAX_DEVICES`, `WHSP_PRO_DAILY_MESSAGES`, `WHSP_PRO_MAX_TTL` | `100`, `20`, `5000`, `7d` | Pro's caps, read like the free ones above |
| `WHSP_ADMIN_EMAIL` | unset | The account that may read `GET /v1/admin/accounts`; unset, nobody may. It's Pro without paying ([Plans](#plans)) |
| `WHSP_PRO_EMAILS` | unset | Comma-separated addresses whose accounts are Pro without paying, for as long as they're listed ([Plans](#plans)) |
| `WHSP_FCM_CREDENTIALS` | unset | The path to a Firebase service account's JSON file (never in the repository): wakes the Android app through FCM (§4, Push). Unset, push is off. A file that can't be read or a key that isn't PKCS#8 RSA stops the server at startup. `whsp-server --check-push` gets an access token with it and says whether that worked, printing no key or token; it checks each push service that is set up and exits `0` when all of them worked |
| `WHSP_FCM_PROJECT` | the file's `project_id` | The Firebase project the app's installations belong to, when it isn't the service account's own |
| `WHSP_APNS_KEY` + `WHSP_APNS_KEY_ID` + `WHSP_APNS_TEAM_ID` + `WHSP_APNS_TOPIC` | unset | Push to the iPhone app through APNs (§4, Push): the path to the Apple team's APNs key (the `.p8` file, never in the repository), that key's id and the team's id (10 letters and digits each), and the app's bundle id (`dev.whsp.app`). Set all four or none: unset, iPhones get nothing; some but not all, a file that can't be read, a key that isn't P-256 in PKCS#8 PEM or an id that isn't one stops the server at startup. One key serves Apple's production and development services both. `whsp-server --check-push` signs a provider token and asks Apple to push to a device token no phone has: Apple refusing only that token proves it takes the key, printing no key or token |
| `WHSP_PUSH_CONTACT` | `https://whsp.dev` | A `mailto:` or `https:` URL in every web push's VAPID JWT, where a push service may reach the server's owner (§4, Push) |
| `WHSP_APPLE_APP_IDS` | unset | Comma-separated iOS apps (`TEAMID.bundle.id`, like `ABCDE12345.dev.whsp.app`) whose password AutoFill may offer this domain's saved passwords: served at `/.well-known/apple-app-site-association` (§3) for apps whose `webcredentials:` entitlement names the domain. The official app names `whsp.dev` only, so it's whsp.dev's to set; a self-hosted server names the apps built for it, or none. One that isn't an app id stops the server at startup |
| `WHSP_ANDROID_APPS` | unset | Comma-separated Android apps as `package=SHA256`, the SHA-256 fingerprint of a certificate the app is signed with (32 bytes in hex, colon-separated, like `keytool -list` prints it); a package signed with several (an upload key and Google Play's app signing key) comes once for each. Served at `/.well-known/assetlinks.json` (§3), so password managers share this domain's logins with the app. One that isn't a package and a fingerprint stops the server at startup |
| `WHSP_MIN_ANDROID_VERSION`, `WHSP_MIN_IOS_VERSION`, `WHSP_MIN_CLI_VERSION`, `WHSP_MIN_BRIDGE_VERSION` | unset | The oldest version (`major.minor.patch`) of each platform's client the server takes (`min_versions`); an older one is refused with `426 update_required` ([Client versions](#client-versions)). Unset, no minimum. Once Android, iOS and CLI are all set, a signed-in client that names no version is refused too. One that isn't a version stops the server at startup. Raise one only once that release has reached everyone (the release checklists) |
| `WHSP_TRUSTED_PROXIES` | unset | Comma-separated reverse proxies (addresses, or IPv4 ranges like `10.0.0.0/8`) whose `Forwarded` / `X-Forwarded-For` name the client. Only a request from one of them is read that way: the client is the rightmost forwarded address that isn't a trusted proxy. Unset, the address that connected is the client |

Rate limits count requests per client address, in memory, in fixed windows; past one the server answers `429 rate_limited`
with `Retry-After`:

| Routes | Requests per window |
| :--- | :--- |
| `POST /v1/auth/login` and `DELETE /v1/account` (together) | `10` per minute |
| `POST /v1/auth/recover/challenge` and `/complete` (together) | `10` per 10 minutes |
| `POST /v1/auth/device/start` | `10` per minute |
| `POST /v1/topics/{topicId}` and `POST /v1/hook/{token}` (together) | `120` per minute |
| `PUT` and `DELETE /v1/account/devices/{deviceId}` (together) | `30` per minute |
| `POST /v1/stripe/webhook` | `1,200` per minute (Stripe sends from a few addresses) |

Expired messages and pairings are swept every `15 s`; each expired message is a `removed` event (§3) to whoever follows its topic.
The same sweep, which also runs at startup, prunes the tombstones older than the longest lifetime any plan has (§3, Sync), the
hourly message counts older than 30 days, and the devices not registered again for `60` days (§4, Devices).

### Plans

A server has one plan, free, whose caps are `WHSP_MAX_TOPICS`, `WHSP_MAX_DEVICES`, `WHSP_DAILY_MESSAGES` and `WHSP_MAX_TTL`. One
with `WHSP_STRIPE_WEBHOOK_SECRET` (whsp.dev) also sells Pro, with the `WHSP_PRO_` caps, by the month or the year through two Stripe
payment links (`upgrade_monthly_url`, `upgrade_yearly_url`). The server holds no Stripe API key and never a card: it learns of a
payment only from Stripe's signed webhook, and keeps the ids and dates (Server Storage).

The accounts at `WHSP_PRO_EMAILS`' addresses and `WHSP_ADMIN_EMAIL`'s are Pro for as long as they're listed, paid or not
(`plan_granted`), on any server, one that sells nothing included; a listed address with no account yet gets Pro when it signs up.

- **Buying.** A client opens a payment link with `client_reference_id=<account_id>` and `prefilled_email=<email>`. The paid
  Checkout Session ties its customer and subscription to that account (or, failing that, the account with the address given at
  checkout; a payment no account matches is listed for the admin). Each paid invoice pays for its period (its lines, leaving out
  credits for unused time). An account may hold several subscriptions (bought twice); each pays for its own periods. Stripe
  doesn't promise the order: an invoice or a subscription's change before its checkout waits for it, a subscription's change
  older than the last one taken changes nothing, and each event counts once.
- **Being Pro.** An account is Pro until the latest period one of its invoices paid for and no refund took back (cut short where
  its subscription ended), and for 3 more days while a subscription renews: not ended, `active`, `trialing` or `past_due` (a card
  being retried), and not set to end (`renews` says so). An `unpaid` subscription gets no grace but comes back once an invoice is
  paid. A whole refund takes back the one payment it refunds, found by its payment intent (a first payment's: Pro ends now); a
  refund no payment here matches changes nothing. Stripe goes on billing until the subscription is cancelled there.
- **Caps.** Every cap is the account's plan's, read when it's checked. An account with more topics than its plan's
  `max_topic_count` (Pro ended, or the cap was lowered) keeps them all, and their messages, but only its oldest topics up to the cap
  (by creation) take messages: the rest are paused, `"disabled":true` in `GET /v1/account/topics`, and a publish to one is
  `403 topic_disabled` on every route. Removing an active topic brings back the next oldest; Pro again brings back all. Devices
  are never signed out: an account at or past its device cap registers no new one. A lower `max_ttl_seconds` shortens only new
  messages.
- **Webhook.** `POST /v1/stripe/webhook` takes Stripe's event exactly as sent (at most `512 KB`), checked against
  `Stripe-Signature` (`t=<seconds>,v1=<hex>`: HMAC-SHA256 of `"<t>." + body` with the secret, any `v1` matching, `t` within 5
  minutes), else `401 invalid_signature`; an event that isn't JSON is `400 bad_request`. It answers `204`. It acts on
  `checkout.session.completed`, `checkout.session.async_payment_succeeded`, `invoice.paid`, `invoice_payment.paid` (which invoice a
  payment intent paid, since API version 2025-03-31), `customer.subscription.created`, `customer.subscription.updated`,
  `customer.subscription.deleted` and `charge.refunded`, and ignores the rest. The Stripe account may sell other products and
  every endpoint gets every event, so a checkout, an invoice and a subscription count only with `product` = `whsp_pro` in their
  metadata (an invoice's is its subscription's, under `parent.subscription_details`): the payment links set it on the session and,
  through `subscription_data`, on the subscription. Others change nothing and are listed nowhere.

---

## 7. Interoperability Test Vectors

Cross-platform parity between Kotlin `:core` (`jvm` + Native) and WebCrypto (`web/src/lib/crypto`) is verified continuously against [protocol/test-vectors.json](../protocol/test-vectors.json).
Among them, `unknown_payload_vector` is a notification whose payload has fields no client knows, which every client must open with the known fields intact, `unknown_fields_vector` a vault with fields no client knows, which every client must write back as read, and `newer_vault_vector` a vault one `version` past the current one, which every client must open and read but refuse to encrypt again. `webhook_payload_vector` is a payload the server sealed for a webhook topic, carrying `via`, which every client must open with `via` intact. `device_name_vector` is a device name sealed under the account vector's `vault_data_key` for its `device_id` (§4, Devices), which every client must open to `name`.

[protocol/api-examples/](../protocol/api-examples/) holds what the server really answers on each route a client decodes, and each event
the account socket sends (`live-*`, status `101`), one file each (`request`, `status`, `body`), written by the server's `ApiExamplesTest`.
Each server test run checks every answer still has its example's shape (its fields and their JSON types, array items one by one);
`WHSP_UPDATE_EXAMPLES=1` rewrites only the examples whose shape changed, since their ids and keys are new on every run. The web's
`examples.test.ts` decodes each one and fails on a field it reads that the server doesn't send.
