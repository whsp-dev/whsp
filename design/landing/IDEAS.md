# whsp.dev landing: ideas

Design exploration for `PLAN.md` W3, not the production page. The prototype is [`prototype.html`](prototype.html): open it in a
browser, no build step. It uses the "Precision Terminal" tokens from `design/tokens.json`, with Inter and JetBrains Mono embedded
from `@fontsource-variable` (both under the SIL Open Font License). WebCrypto needs a secure page: `file://`, `https://` or
`localhost` work (`python3 -m http.server -d design/landing`); a preview that loads it as a `data:` URL can't seal.

## What the page has to do in five seconds

1. **What:** push notifications from your scripts and servers to your devices, one line: `whsp pub "backup finished"`.
2. **Why it's different:** the server in the middle only ever sees ciphertext, and a machine's key can send but never read.
3. **What to do next:** open the web app, or install the CLI on this machine, with instructions for the machine you're on.

Everything else (self-hosting, retention, the security model, ntfy) is below the fold for people who scroll.

## Four concepts

### A. "Watch it get sealed": a live sealed-box inspector

- **Headline:** *Push notifications the server can't read.*
- **First screen:** the headline and a one-line subhead on the left; on the right, a field already holding `backup finished` and a
  **Seal and send** button. Under them, three stacked panes: **this page** (the plaintext JSON), **the relay** (the base64url
  envelope), **your device** (the opened notification).
- **What animates and why:** real WebCrypto, in the page, the way `PROTOCOL.md` §2 describes it: a P-256 topic key is made on load,
  each send uses a fresh ephemeral key, HKDF-SHA256, AES-256-GCM. The ciphertext scrambles into place byte by byte, then the
  notification opens. Visitors can type their own text and watch it change. It proves the claim instead of making it.
- **Instructions:** a section below, tabbed by platform, preselected from the user agent.
- **Coming soon:** a muted "Android and iOS: coming soon" line under the device pane, with the notification shown in the web app's
  look, not a phone's.
- **Weak spot:** a pane full of base64 means nothing to someone who doesn't already care about encryption. It explains *how*
  before it explains *what*.

### B. Terminal first: one line in, a notification out

- **Headline:** *One line from any script. A notification on every device.*
- **First screen:** a terminal window types `whsp pub "backup finished"` and a notification lands in a device frame beside it.
  The install command and **Open the web app** sit under the headline.
- **What animates and why:** the typing, then the notification sliding in. It shows *what whsp does* in two seconds and looks like
  every developer's working day.
- **Instructions:** the terminal's first typed line is the install command for the visitor's OS (Homebrew on macOS, the tarball on
  Linux, "use the web app or WSL" on Windows), with tabs to switch.
- **Coming soon:** the device frame is a browser tab today; a "phone apps coming soon" note beside it.
- **Weak spot:** ntfy, Pushover and Gotify could all use the same hero. Nothing on the first screen says "end to end".

### C. Who sees what: three columns

- **Headline:** *Your machine seals it. The server carries it. Only your devices can read it.*
- **First screen:** three columns, **your machine**, **whsp relay**, **your devices**, each with a list of what it holds (keys,
  plaintext, ciphertext, topic name), crossed out where it doesn't.
- **What animates and why:** on scroll, a message moves left to right and the relay column's view stays redacted. It is the
  security model as a picture, the clearest answer to "why trust it".
- **Instructions:** under the diagram, the column for "your machine" expands into install steps for the detected OS.
- **Coming soon:** the "your devices" column lists *web app (today)*, *CLI*, *Android, iOS (coming soon)* with a status label on
  each.
- **Weak spot:** a diagram is a second step, not a hook. It needs a headline above it that already says what whsp is.

### D. The postcard and the envelope

- **Headline:** *Most push services read your notifications. whsp can't.*
- **First screen:** two columns side by side: a postcard (a plain-text push travelling through a typical relay, readable) and a
  sealed envelope (the same message through whsp, ciphertext). A comparison table follows: encryption, retention, write-only keys,
  self-hosting.
- **What animates and why:** the two messages travel together; the postcard's text stays visible in the middle, the envelope's
  turns to noise.
- **Instructions:** as in A.
- **Coming soon:** in the comparison table, a row for mobile apps marked "coming soon".
- **Weak spot:** it leads with a competitor and a fear, which reads defensive. The comparison belongs lower on the page, stated
  fairly.

## Recommendation: B's hook driving C's picture, with A's real crypto

The prototype builds one hero that does all three jobs in order:

1. **A terminal types `whsp pub "backup finished"`** (B). Anyone gets *what it does* from the first line.
2. **The message travels through three panes, your machine → the relay → your devices** (C). The relay pane shows the real
   envelope, so *why it's different* is visible, not claimed.
3. **The sealing is real WebCrypto** (A): a fresh P-256 topic key per visit, the `PROTOCOL.md` §2 envelope byte for byte (version
   byte, ephemeral key, IV, ciphertext and tag). Visitors can edit the message and send it again. Nothing leaves the page.

Why this one: B alone is indistinguishable from ntfy, A alone is too technical to hook, C alone is a diagram without a hook. Put
together, they read as one sentence: *type this, the server sees noise, your phone sees the message.* It is also the W3 plan's
"live sealed-box inspector" in its most legible form, and it needs no sign-up.

### What the rest of the page holds

- **Get started**, with tabs for macOS, Linux, Windows and phones, preselected from `navigator.userAgentData.platform` or the
  user-agent string, remembered in `localStorage` only as a convenience. Each tab is honest about its state:
  - macOS: Apple silicon binary today; `brew install whsp-dev/whsp/whsp` labelled **planned**.
  - Linux: x64 and arm64 binaries; the apt, dnf and AUR packages labelled **planned**.
  - Windows: no CLI. The web app, or the Linux CLI inside WSL.
  - Phone: the web app in the browser today; Android and iOS apps **coming soon**.
- **Where it runs**: four cards with a status label each: *Web app: works today*, *CLI on a server* (CI, cron, NAS, Home
  Assistant), *CLI on your desktop*, *Android and iOS: coming soon*.
- **Keys with one job each**: write-only publish keys, browser-approved CLI sign-in, a recovery key shown once, nothing kept on
  disk in the browser.
- **Pricing**: Free with its limits, Pro coming soon, and self-hosting at no cost; the intro says every plan has the same
  encryption, so paying buys room, not privacy (PLAN.md, Limits).
- **Free and open source**: a link to the repo, the licence named, and self-hosting with the same binary.

### Coming soon, without overpromising

Phones appear only as a status label ("coming soon", never a date and never store badges), and the phone tab in Get started
points to what works today: the web app in a mobile browser.

## Facts the page states, and where they come from

| Claim | Source |
| :--- | :--- |
| The relay sees only ciphertext and never holds a key, topic name or password | `docs/ARCHITECTURE.md`, Security model 1 |
| Write-only publish keys (`whsp_pub_…`) for machines | `docs/ARCHITECTURE.md` 2; `PROTOCOL.md` §1 |
| Every topic belongs to an account | `docs/ARCHITECTURE.md` 3 |
| Recovery key `whsp_rec_…` shown once | `docs/ARCHITECTURE.md` 5 |
| CLI sign-in approved in the browser | `docs/ARCHITECTURE.md` 6; `whsp --help` |
| `whsp pub "backup finished"` sends with `WHSP_PUB_KEY` set, no sign-in | `cli/.../Help.kt` |
| Default server `https://whsp.dev` | `cli/.../Help.kt` (`WHSP_SERVER`) |
| CLI binaries: macOS arm64, Linux x64 and arm64; no Windows | `README.md`, `PLAN.md` R1 and R8 |
| Homebrew and Linux packages planned | `PLAN.md` R7, R8 |
| Messages kept 3 days by default, 1 hour to 7 days | the `web-inbox` branch (not yet on `main`, see decision 4) |
| Hosted and self-hosted run the same binary | `docs/ARCHITECTURE.md` 8 |

### ntfy, checked against docs.ntfy.sh (2026-12-05)

| Claim | Verdict | Source |
| :--- | :--- | :--- |
| No end-to-end encryption | Holds, worded carefully: the docs offer none, and the FAQ says to run your own server if you don't trust the operator | [FAQ: can you spy on me?](https://docs.ntfy.sh/faq/#will-you-know-what-topics-exist-can-you-spy-on-me) |
| Messages also go through Firebase on ntfy.sh | Holds: the FAQ says all messages are also published to FCM | [FAQ: is Firebase used?](https://docs.ntfy.sh/faq/#is-firebase-used) |
| Default message cache 12 hours | Holds for the server default (`cache-duration`). The docs don't state the value on the public ntfy.sh | [Config: message cache](https://docs.ntfy.sh/config/#message-cache) |
| Topics open by default, the topic name is the password | Holds: by default "everyone can read and write to any topic" | [Config: access control](https://docs.ntfy.sh/config/#access-control); [Publish: picking a topic](https://docs.ntfy.sh/publish/#picking-a-topic) |
| "ntfy has no write-only keys" | **Wrong as stated.** ntfy has write-only ACL entries per user and topic. Its access tokens are whole-account ("granular access tokens are on the roadmap") | [Config: ACL](https://docs.ntfy.sh/config/#access-control-list-acl); [Config: access tokens](https://docs.ntfy.sh/config/#access-tokens) |
| Self-hosting | **Not a difference.** ntfy self-hosts too, under Apache 2.0 and GPLv2 | [FAQ: can I self-host it?](https://docs.ntfy.sh/faq/#can-i-self-host-it) |

So the prototype's comparison says: ntfy's write-only permission is an ACL the server enforces, while whsp's publish key is a
cryptographic key that can't decrypt, even if the server is compromised. It lists self-hosting as something both do, not a
difference.

## Decisions for the owner

1. **Licence.** Settled (2026-12-06): the PolyForm Strict License 1.0.0 with two additional permissions (`LICENSE`, and the
   README's Licence section). It is source-available, not open source, so the page never says "open source": the prototype's
   "Free and open source" and its `LICENCE-TBD` become "Source available" and "PolyForm Strict".
2. **Repo URL.** Settled (2026-12-06): `https://github.com/whsp-dev/whsp`, private until launch. The site links to it with GitHub's
   mark, and no longer marks it as a placeholder.
3. **Headline.** Settled (2026-12-08): *Private alerts from everything you run.*, in line with the store listings. The
   prototype's *Push notifications the server can't read.* stopped being true of every topic once webhook topics came.
4. **Retention numbers.** `main` keeps messages 24 hours by default, with 1 minute to 7 days allowed. The `web-inbox` branch moves
   to 3 days by default, with 1 hour to 7 days. The prototype uses the new numbers; the real page waits for that merge.
5. **Install command on macOS.** Show `brew install` labelled planned, as the prototype does, or show only the binary download
   until R7 ships?
6. **Comparing with ntfy by name.** Settled (2026-12-06): no comparison on the site. A table on our own page can't be fair to a
   mature project, so the page says what whsp does and leaves the comparing to the reader. The checked claims below stay as a
   record.
7. **Real sealing on the page.** The prototype seals with the `PROTOCOL.md` §2 recipe but isn't checked against
   `protocol/test-vectors.json`. W3 should reuse `web/src/lib/crypto/`, which is.

## Notes for building W3 later

- The hero becomes a Svelte component calling `src/lib/crypto/` (`seal`, `open`), not a copy of the recipe.
- The prototype is plain HTML with the token values copied in by hand, and mimics the app's `ThemeToggle` (system, light, dark;
  `whsp.theme`). W3 uses the real ones: `app.css`, `tokens.css`, the shadcn `Button` and `ThemeToggle.svelte`.
- One difference on purpose: long prose is set in Inter for readability, where the app's body default is JetBrains Mono.
- The OS detection runs only in the browser (the site is static); the server-rendered page shows the Linux tab or all tabs.
- `e2e/a11y.spec.ts` needs entries for the landing in both themes, and a keyboard spec for the tabs, the theme switch and the send form.
- The animation runs once when the hero comes on screen and then waits for the visitor. With `prefers-reduced-motion`, everything is shown at once.
