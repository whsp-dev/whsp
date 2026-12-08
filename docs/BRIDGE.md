# The bridge: publishing from apps that can't seal

An app that can send to ntfy, or call a URL, but can't run `whsp pub` (Home Assistant, Uptime Kuma, Grafana, Proxmox, a router)
sends to a bridge instead. The bridge takes ntfy's publishing format, seals each message with the publish key in its request,
and posts only the ciphertext to the relay's `POST /v1/topics/{topicId}` (docs/PROTOCOL.md §3). The relay and its wire don't
change, and the relay never sees the message (docs/ARCHITECTURE.md, Security model 11).

The bridge runs where the person chooses: `whsp bridge` on their own machine or in Docker (Running it, below). It takes what
this page describes and passes `protocol/bridge-cases.json`.

## Running it

```bash
whsp bridge                          # this machine only: 127.0.0.1:8090
whsp bridge --listen 0.0.0.0:8090    # the whole network
```

### In Docker

`scripts/bridge-image.sh` builds the image (`deploy/bridge/Dockerfile`, Debian 13 slim, about 180 MB) from the CLI linked on a Mac:
this machine's architecture loaded as `whsp-bridge:dev`, or `--push <image>` for linux/amd64 and linux/arm64. whsp's `LICENSE`
and the licences of what the binary includes are in the image at `/usr/share/doc/whsp/`. It listens on all of the container's
addresses, so publish the port only where the senders are:

```bash
docker run -d --name whsp-bridge --restart unless-stopped -p 127.0.0.1:8090:8090 whsp-bridge:dev   # apps on this host
docker run -d --name whsp-bridge --restart unless-stopped -p 8090:8090 whsp-bridge:dev             # the whole network
```

A release that needs it (older bridges would get something wrong; its PLAN.md item says so) raises the bridge's minimum once
the image is pushed for both architectures under the version's tag and `latest`: set `WHSP_MIN_BRIDGE_VERSION` to it on whsp.dev
and restart. Never before, or every bridge is refused with nothing to update to.

Arguments after the image go to `whsp bridge` (`--server https://whsp.example.com`), or set `WHSP_SERVER`. It runs as `nobody`
under `tini`, so `docker stop` ends it at once, and has no `HEALTHCHECK` (the image has no HTTP client): point an orchestrator's
check at `GET /health`.

`--server` (or `WHSP_SERVER`) picks the relay, `https://whsp.dev` by default. It needs no sign-in and holds no secret key. It
prints one line per message sent (`sent <message id>`) and per refusal (`refused <status> <code>`), never a key, a body or an
address. It runs until stopped (Ctrl-C or SIGTERM), then exits `0`.

It names itself to the relay as `bridge/<version>`, and asks the relay's minimum for it (`/v1/config`) at start and once an hour.
Under it, it keeps running, so a container isn't restarted in a loop, but the relay refuses each message (`426 update_required`,
Answers) and the bridge logs, at start and hourly, never per message:

```
whsp bridge: update required: this bridge (1.3.0) is too old for https://whsp.dev, which needs 1.4.0 or later: pull the new image and recreate the container
```

To update it, pull the new image (or build it again) and recreate the container with the same `docker run`: `docker rm -f
whsp-bridge` first.

## Sending to it

The publish key (`whsp topics key <topic>`) stands where ntfy has a topic name:

```bash
curl -H "X-Title: Laundry" -d "Washing machine done" http://192.168.1.20:8090/whsp_pub_…
```

| Method and path | What it takes |
| :--- | :--- |
| `POST` or `PUT /<publish key>` | The body is the message; options in headers or query parameters |
| `GET`, `POST` or `PUT /<publish key>/publish` (also `/send`, `/trigger`) | The same, for apps that can only GET: options as query parameters |
| `POST` or `PUT /` | JSON naming the publish key as `topic` (below) |
| `GET /health` | `{"status":"ok","service":"whsp-bridge"}` |

### Options

Each option is a header (any case) or a query parameter, by any of its names:

| Option | Names | Value |
| :--- | :--- | :--- |
| Message | `X-Message`, `Message`, `m` | Used when the body is empty; the body wins otherwise. With neither, the message is `triggered` |
| Title | `X-Title`, `Title`, `t` | Text |
| Priority | `X-Priority`, `Priority`, `prio`, `p` | `1` to `5`, or `min`, `low`, `default`, `high`, `max`, `urgent`. A browser's own `Priority: u=…` header is ignored |
| Tags | `X-Tags`, `Tags`, `Tag`, `ta` | Separated by commas |
| Click | `X-Click`, `Click` | An `http` or `https` URL; any other kind is left out |
| Actions | `X-Actions`, `Actions`, `Action` | Up to 3, separated by `;`: `view, <label>, <url>`, fields quoted (`"Open, now"`) or named (`label=Logs`), or a JSON array as below. `broadcast`, `http` and `copy` actions are left out, as is a `view` whose URL isn't `http` or `https` |
| TTL (whsp's own) | `X-TTL`, `TTL` | How long the relay keeps it: `12h`, `3d`, or seconds; from `1h` to the relay's longest (`7d` on whsp.dev). Default `3d` |

### JSON

```json
{"topic": "whsp_pub_…", "message": "Release v1.0 is live", "title": "Deploy", "priority": 4, "tags": ["ci"],
 "click": "https://ci.example.com/1", "actions": [{"action": "view", "label": "Logs", "url": "https://ci.example.com/1/logs"}],
 "ttl": "12h"}
```

`priority` is a number or a name, `ttl` seconds or `"12h"`. Other fields are ignored.

### Left out

What whsp can't show is dropped and the message still arrives: attachments (`X-Attach`, `X-Filename`), icons, markdown, e-mail
and phone calls, scheduled delivery (`X-Delay`), and ntfy's caching and Firebase switches.

## Answers

A message sent is `200` with the relay's id and times in seconds:

```json
{"id": "…", "time": 1767225600, "expires": 1767484800, "event": "message"}
```

A refusal is `{"error": "<code>", "message": "<for people>"}`, like the relay's (docs/PROTOCOL.md, Errors):

| Status | Code | When |
| :--- | :--- | :--- |
| 400 | `bad_key` | The path, or JSON's `topic`, isn't a publish key: a secret key, a topic name, or a key that doesn't decode |
| 400 | `bad_request` | A priority that isn't one, an action of no known kind or without a label and URL, more than 3 actions, JSON that doesn't parse or has a field of the wrong type |
| 400 | `bad_ttl` | A TTL that isn't hours, days or seconds from `1h` (the relay shortens one longer than it keeps, and `expires` says so) |
| 404 | `not_found` | A path the bridge doesn't serve |
| 405 | `method_not_allowed` | A method the path doesn't take; `Allow` lists the ones it does |
| 413 | `payload_too_large` | A body over `48 KB`, or one that sealed comes to more than the relay's `64 KB` |
| 502 | `relay_unreachable` | The relay can't be reached |
| 500 | `server_error` | Anything unexpected |

Any other refusal is the relay's, passed on with its status and code: `unknown_topic` (no account holds the key's topic: it was
removed, or the key is mistyped), `rate_limited` with its `Retry-After`, and `daily_limit` (the account's topics took their messages
for the day, UTC) with its `limit` and a `Retry-After` until the next day starts, and `426 update_required` (the bridge is older than
the relay takes: update it, Running it).

## Security

- The hop to the bridge is plain text, so it listens on `127.0.0.1` unless `--listen` says otherwise, and says so when it does.
  It belongs on the sending app's host or a network the person trusts, never open to the internet; a service on the internet
  gets the person's own Cloudflare Worker (PLAN.md B2), which has HTTPS.
- Whoever reaches it can send to a topic whose publish key they have, as with the key itself, and read nothing. A URL holding a
  publish key, saved in an app's settings, is as sensitive as the key: removing the topic stops it.
- Its sends share its address's rate limit at the relay (docs/PROTOCOL.md §6).
