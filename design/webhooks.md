# Two ways in: Sealed and Webhook topics

Mockups: `webhooks.html` (same folder). Decided 2026-12-08 (PLAN.md, Webhook topics). For webhook topics only, it
reverses ARCHITECTURE.md's Security model 11 and AGENTS.md's first rule. Sealed topics stay end-to-end.

## Behaviour

- **A topic receives messages one of two ways, picked when it's made**, each described in two sentences that pair up (how
  you send, then who seals it):
  - **Sealed:** "Send with `whsp pub`, a script or the bridge. Each message is sealed before it leaves, so only your devices
    can read it."
  - **Webhook:** "Post from Home Assistant, Uptime Kuma or anything that can call a URL. whsp.dev seals each message as it
    arrives."

  The app uses shorter versions: "Send with `whsp pub` or a script. Sealed before it leaves, so only your devices can read
  it." and "Post from any app that can call a URL. whsp.dev seals each message as it arrives."
  Both are offered as two equal cards under "How it receives messages". Sealed is picked when the form opens, but it isn't
  labelled as recommended. CLI: `whsp topics add <name> [--webhook]`.
- **The way is fixed for the topic's life.** The line under the choice says so before the topic is made: "You can't change
  this later. To switch, make a new topic with the other way." The "sealed" or "webhook" word on the topic repeats it on
  hover: "Set when the topic was made. To switch, make a new topic." Switching would break every sender anyway, because
  sealed senders use the publish key and webhook senders use the URL.
- **Every topic shows its way, the same way for both:** the badge (a lock or the webhook icon, in the accent colour), the
  added line ("· sealed" or "· webhook") and the app's topic list. Today's badge is a terminal prompt for every topic, and it
  becomes the lock.
- **A webhook topic's card** has the Webhook URL (masked, reveal, copy, **New URL**) where a sealed topic has its publish key.
  Its Send tabs are curl, Home Assistant, ntfy, Service (a service's URL and setup, design/webhook-templates.html) and Test
  from here. The secret key row is the same for both.
- **The inbox doesn't change.** There's no mark on any message, because the topic chip already tells you the topic. The app's
  message page keeps its lock line: sealed messages say "Opened on this device. The server holds only the sealed copy."
  (`message_opened_here`), and webhook messages say "Came by webhook and sealed when it arrived. Opened on this device."
- **Tone:** the difference is said once, in the two descriptions you choose between. There's no warning colour, alert icon
  or tick box.

## Wire (the contract every module builds to)

PROTOCOL.md becomes the source of truth once H1 lands; until then this section is. Names here are final.

- **Vault (`VaultTopic`, web `vault.ts`):** two new fields, both ignored by older clients: `kind` (`"sealed"` or
  `"webhook"`, absent means `"sealed"`) and `webhook_token` (the topic's current token, present only on a webhook topic).
- **Token:** `whsp_hook_` + Base64URL (no padding) of 32 random bytes, made by the client and saved in the vault before the
  server hears of it: the vault is the source of truth, so a failed call never loses a URL. The server keeps only
  `SHA-256(token)`. The URL is `<server>/v1/hook/<token>`.
- **Registering:** `PUT /v1/account/topics/{topicId}`, as today. No body (or `{"kind":"sealed"}`) registers a sealed
  topic, unchanged. A webhook topic sends `{"kind":"webhook","public_key":"whsp_pub_...","webhook_token":"whsp_hook_...",
  "vault_revision":n}`, after saving the token in the vault, with the revision that vault has; the server checks the key
  derives `{topicId}` (`400 bad_key` if not) and the token's shape (`400 bad_webhook_token`), and answers `201` with no body.
  The same again answers `204`; another token for a held webhook topic is `409 webhook_token_differs` (that's the token
  route's job), a token another topic has is `409 webhook_token_taken`, and a different kind for a held topic is
  `409 wrong_topic_kind`.
- **New token:** `POST /v1/account/topics/{topicId}/webhook-token`, Bearer, `{"webhook_token":"whsp_hook_...",
  "vault_revision":n}`, the token saved in the vault first: `204`, and the old token stops at once. The token the topic has
  already is `204` too, so a client can send again blindly. `404 unknown_topic` if the account doesn't hold it,
  `409 wrong_topic_kind` on a sealed topic.
- **The vault's revision:** both carry the revision of the vault the token was read from, and the server refuses one that
  isn't the vault's revision now with `409 vault_conflict`. Without it, a device holding an older vault could put back a token
  another device had just replaced.
- **Mending:** `GET /v1/account/topics` lists the account's topics with their kind and, for a webhook topic,
  `webhook_token_hash` (Base64URL of `SHA-256` of the token). A client whose vault holds a webhook topic the list lacks, or
  one whose token hashes differently (a new token saved whose call failed), sends the vault's token again. The CLI does this
  on `whsp topics url`; the web and the app when they load topics.
- **Publishing:** `POST /v1/hook/{token}` (no session; `PUT`, a trailing slash and one more path segment too, so "the URL as
  the server, any word as the topic" works in every ntfy setting), body as in Payload below. `200` with only the stored message's `id`
  and `expires_at_ms` (docs/PROTOCOL.md §3). The server seals the payload with the topic's public key (the same `v1` sealed
  box, `core`'s `seal`) and stores it through the same path, so the 64 KB ciphertext cap, TTL rules, `daily_limit`, the 200-message cap, sync, live
  events and push are unchanged. An unknown or rotated token is `404 unknown_topic`. A body over `32 KB` (`1 MB` with `?template=`) is
  `413 payload_too_large`. Rate limit: the same per-address limit as `POST /v1/topics/{topicId}` (§6 table).
- **`via`:** the server sets `"via": "webhook"` in the `NotificationPayload` it seals. Absent on everything else. Clients
  that don't know it ignore it.
- **Sealed route on a webhook topic:** `POST /v1/topics/{topicId}` for a webhook topic is `409 wrong_topic_kind`.
- **Always on:** webhook topics are a core feature, with no setting to turn them off and no flag in `/v1/config`: every
  client offers them.
- **New error codes** (PROTOCOL.md Errors table, `ApiConventionsTest`): `400 bad_payload` (the webhook body: wrong type,
  no `title` or `body`, not UTF-8; the message names the field), `400 bad_webhook_token`, `409 wrong_topic_kind`,
  `409 webhook_token_differs`, `409 webhook_token_taken`.
- **Logs** never carry the token, its hash, the body or the headers.

## Payload

The webhook takes one documented shape, and ntfy's dialect of it: most tools that "support ntfy" (Uptime Kuma, Healthchecks.io,
Gatus, borgmatic, Node-RED's and n8n's ntfy nodes, Tautulli, Netdata…) send ntfy's JSON or its headers to the URL a person gives
them, and with it they work with nothing to set up. Researched 2026-12-09 from each tool's source: about 50 services, in six
shapes (ntfy's JSON, ntfy's headers, ntfy's query string, ntfy's topic in the body, a body the person writes, a fixed JSON of
the service's own). The first two work; a body the person writes needs a setup guide; a fixed JSON (GitHub, Grafana,
Alertmanager, Servarr, Diun, Netdata Cloud) is read by a template named on the URL, `?template=github` (docs/PROTOCOL.md §3,
Templates). The query string and a topic in the
body are not taken (below).

The body is JSON when it says so (`Content-Type: application/json`) or when it looks like it: no type, or any type but
`text/plain`, and the body, trimmed, is a JSON object. So `curl -d '{"title": "…"}' <url>` works without a header (curl's
`-d` labels its body `application/x-www-form-urlencoded`, and many apps send no type at all). `text/plain` is never parsed:
it's how a sender says "this is text, even if it starts with `{`". The forms:

- **JSON**, the form the docs lead with. It uses the field names of the sealed payload (PROTOCOL.md §2), so a message has
  one shape everywhere:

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

  ntfy's names are read too: `message` for `body` and `click` for `click_url` (ours win when both are sent), and of ntfy's
  actions only a `view` is kept, the one kind that opens a URL. A message needs a `title` or a `body` (strings); the rest is
  optional. `priority` is 1 to 5 (default 3), as a number, a string, or ntfy's name for it (`min` `low` `default` `high`
  `max` `urgent`),
  `tags` a list of strings, `click_url` and each action's `url` an `https` or `http` URL, at most 3 `actions`. `ttl_seconds`
  is read by the server, like the sealed route's, and is not sealed. A field with the wrong type, or JSON with neither
  `title` nor `body`, is `400 bad_payload`, with a message naming the field, so a sender sees what to fix. Fields the
  server doesn't know are ignored, as in the sealed payload, so new ones (attachments, say) can be added without breaking
  older senders.
- **Plain text** (`text/plain`, or a body that isn't a JSON object): the whole body becomes the message `body`, for apps
  that can only send a fixed string. Bytes that aren't UTF-8 are `400 bad_payload`.
- **ntfy's headers** fill in what the body doesn't say: `Title`, `Priority`, `Tags` (comma-separated), `Click` and `Message`
  (the text when the body is empty), by any of ntfy's names (`X-Title`, `t`, `p`…). A bare `Priority` that isn't ntfy's is
  ignored: it's also HTTP's own (RFC 9218), which browsers send on every request. A value may be RFC 2047-encoded, as
  ntfy takes text that isn't ASCII. `Actions` and the rest are not read.
- **Not taken:** query parameters (`?title=`, `GET …/publish`): query strings end up in the access logs of every proxy in
  front of the server, which would put message text on disk. That leaves out Radarr, Sonarr and Prowlarr's ntfy connection,
  which sends everything that way. Nor ntfy's topic in the body, posted to the server's root (Home Assistant's ntfy
  integration, Apprise's and newer Shoutrrr's `ntfy://`): the token would leave the path.
- **Attachments, later:** a JSON field `attachments: [{url, name, type}]` for files linked by URL, and
  `multipart/form-data` for uploads: a `payload` part holding the JSON above, plus one part per file (the shape Discord and
  Slack webhooks use). Both fit beside the forms above without changing them. Files would be sealed the same way as the
  message, which is its own design (a sealed topic's attachments are a wire change).

## Docs and site this touches

`docs/ARCHITECTURE.md` (Security model 3, 4 and 11), `docs/PROTOCOL.md` (§1, §3 routes and errors, §4 topic routes, §6
rate limits), `AGENTS.md` (the first rule becomes "for a sealed topic"), `README.md`, the vault format (a topic's way and token),
the privacy policy (a section and a table, as mocked), the landing page and FAQ, `docs/BRIDGE.md` and PLAN.md's Webhooks
section (the bridge stays the way to post to a sealed topic from a URL-only app; B2 may go), the store listings' privacy
answers, the changelog, and all 14 locales.
