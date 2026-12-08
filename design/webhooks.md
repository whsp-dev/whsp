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
  Its Send tabs are curl, Home Assistant and Browser. The secret key row is the same for both.
- **The inbox doesn't change.** There's no mark on any message, because the topic chip already tells you the topic. The app's
  message page keeps its lock line: sealed messages say "Opened on this device. The server holds only the sealed copy."
  (`message_opened_here`), and webhook messages say "Came by webhook and sealed when it arrived. Opened on this device."
- **Tone:** the difference is said once, in the two descriptions you choose between. There's no warning colour, alert icon
  or tick box.

## Wire (sketch)

- Registering a webhook topic sends its public key with its `topic_id` and gets the token back once. The server keeps
  `SHA-256(token)` and the public key. The token goes in the vault so every device can show it. `POST .../webhook/rotate`
  replaces it.
- `POST /v1/hook/{token}`. The message is always in the body; the URL and headers carry nothing of it. It returns `202` with
  the `RelayMessage`. Limits, TTL and the daily count are the same as on the sealed route. An unknown token is
  `404 unknown_topic`. See the Payload section for what the body can be.
- A webhook topic refuses sealed envelopes on `POST /v1/topics/{topicId}`, so a topic's way is the whole truth about it.
- `/v1/config` gains `allow_webhooks` from `WHSP_ALLOW_WEBHOOKS` (default true). When it's off, the form shows Sealed only
  and the route is `404`.
- Logs never carry the token, the body or the headers.

## Payload

The webhook takes one documented shape and nothing looser, so every message maps cleanly onto a notification. Services that
post their own JSON (GitHub, Grafana and the like) come later, as named integrations built on this shape (PLAN.md H7).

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

  A message needs a `title` or a `body` (strings); the rest is optional. `priority` is an integer from 1 to 5 (default 3),
  `tags` a list of strings, `click_url` and each action's `url` an `https` or `http` URL, at most 3 `actions`. `ttl_seconds`
  is read by the server, like the sealed route's, and is not sealed. A field with the wrong type, or JSON with neither
  `title` nor `body`, is `400 bad_payload`, with a message naming the field, so a sender sees what to fix. Fields the
  server doesn't know are ignored, as in the sealed payload, so new ones (attachments, say) can be added without breaking
  older senders.
- **Plain text** (`text/plain`, or a body that isn't a JSON object): the whole body becomes the message `body`, for apps
  that can only send a fixed string. Bytes that aren't UTF-8 are `400 bad_payload`.
- **Not taken:** headers (`Title`, `X-Priority`…) and query parameters (`?title=`, `GET …/publish`). Headers are ASCII
  only, so a title in Japanese or with an emoji needs RFC 2047 encoding (ntfy documents that workaround). Query strings end
  up in the access logs of every proxy in front of the server, which would put message text on disk. If a real app turns out
  to need ntfy's headers (B1 tests them on a NAS), a compatibility layer can be added then.
- **Attachments, later:** a JSON field `attachments: [{url, name, type}]` for files linked by URL, and
  `multipart/form-data` for uploads: a `payload` part holding the JSON above, plus one part per file (the shape Discord and
  Slack webhooks use). Both fit beside the forms above without changing them. Files would be sealed the same way as the
  message, which is its own design (a sealed topic's attachments are a wire change).

## Docs and site this touches

`docs/ARCHITECTURE.md` (Security model 3, 4 and 11), `docs/PROTOCOL.md` (§1, §3 routes and errors, §4 topic routes, §6
setting), `AGENTS.md` (the first rule becomes "for a sealed topic"), `README.md`, the vault format (a topic's way and token),
the privacy policy (a section and a table, as mocked), the landing page and FAQ, `docs/BRIDGE.md` and PLAN.md's Webhooks
section (the bridge stays the way to post to a sealed topic from a URL-only app; B2 may go), the store listings' privacy
answers, the changelog, and all 14 locales.
