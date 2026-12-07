# What's new: the change log

Mockups: `changelog.html` (same folder). Nothing changes on the server, the wire or the vault.

## Translated, always

Decided (2026-12-07): the change log is translated into every locale the clients ship, like the rest of their copy, and never
falls back to English. Each item's sentence is written in English and translated in the same commit, with
`docs/GLOSSARY.md`'s terms. A cut refuses while any locale lacks one of its items, and `--check` fails on a missing or extra
sentence, so no release ships part-English. Unlike the legal pages, which stay whole per locale, its sentences are ordinary copy.

## How it's made

Built so anyone can add an item or cut a release with one command and get the same files, the way `design/tokens.json` and
`scripts/sync-tokens.mjs` work. Shipped inside each client: no route, no fetch, it works offline and while locked, and the
server learns nothing.

### The source: `changelog/` at the repo root

- **`changelog/releases.json`** holds the structure and no words: `items`, every item ever, by id, in the order written
  (`"app-topics": { "kind": "new" | "better" | "fixed", "clients": ["web", "android", "ios"], "notable": true }`), and
  `releases`, newest first (`{ "client": "web" | "app", "id": "2026-12-12" | "1.1.0", "date": "2026-12-12", "items": [ids] }`).
  An item is unreleased for a client until one of that client's releases lists it, so a shared item is cut once by each.
- **`changelog/<locale>.json`**, one per locale, named as `web/messages/` names them (`en-GB.json`, `de.json`, …): `{ "<item id>":
  "<sentence>" }`, one sentence per item, nothing else. `en-GB.json` is the reference (LOCALISATION.md, rule 9).
- **One item reaches one wording.** A change both clients get but describe differently ("the topic filter", "the chips") is two
  items, one for `web`, one for `android` and `ios`.

### The generated files (never edited, committed, `--check` in `scripts/lint.sh`)

`node scripts/sync-changelog.mjs` writes:

| Client | File | What |
| --- | --- | --- |
| Web | `web/src/lib/changelog/releases.ts` | The web's releases with each item's text per locale; the page picks the reader's locale from the Paraglide runtime |
| App | `composeResources/values*/changelog.xml` | One string per released app item, `changelog_<id>` (underscores), in every `values-*` folder; the script, not `TranslationParityTest`, checks they're all there |
| App | `mobile/shared/.../ui/changes/Releases.kt` | The app's releases, each item pointing at its `Res.string.changelog_<id>` |

### The commands

| When | Command | What it does |
| --- | --- | --- |
| With every change a person notices, in its commit | Add it to `releases.json` `items` and to every `changelog/<locale>.json`, then `node scripts/sync-changelog.mjs` | Adds the item; regenerates (an unreleased item ships in neither client) |
| Before `deploy/push.sh` | `node scripts/sync-changelog.mjs cut web`, then commit `docs: cut the web's change log` | Moves the unreleased items with `web` into a release dated today (UTC), or into today's if there is one, as a second deploy in a day gets the same date |
| When `whsp.version` is raised | `node scripts/sync-changelog.mjs cut app`, in the version's commit | Moves the unreleased `android`/`ios` items into a release named by `gradle.properties` `whsp.version` |
| Any time | `node scripts/sync-changelog.mjs --check` (lint runs it) | Fails, naming the item, on: a generated file out of date; an item missing from, or extra in, any locale; an unknown kind or client; a duplicated id; releases out of order; an item in two releases of one client |

Every command refuses while any locale lacks a sentence, so a release never ships part-English. Each platform of the app shows only
the items that reach it: an `ios`-only item isn't listed on Android, so nothing needs a platform label.

### Later, from the same source

- Play's and the App Store's release notes: fastlane writes `metadata/android/<locale>/changelogs/<version code>.txt` from the
  app's newest release and drops `skip_upload_changelogs` (500 characters on Play: the script fails a release that runs over).

The docs that own these facts: a row in LOCALISATION.md's "Where things live", the cut in README.md's deploy steps and MOBILE.md's
R-A3, and a line in AGENTS.md (a change a person notices adds its item).

## Where you open it

- **Web:** `/app/changes`, open to anyone, signed in or not (nothing on it is secret), from a "What's new" link in the app's
  footer. Its own entry in `e2e/app/a11y.spec.ts`.
- **App:** Settings → about → **What's new**, above About; the row's value is the installed version, with the unread square
  while a release hasn't been seen.

## When the pop-up shows

Once per update, the first time you open whsp after it: a bottom sheet in the app, a dialog on the web, over the inbox. It lists
the unseen releases' `notable` items, three at most, then a count of the rest; **Got it** (primary) or **See every change**.
Either, the scrim or back closes it and marks it seen. "Seen" is the newest release this device has shown: `localStorage`
`whsp.changes.seen` on the web, the app's preferences on the app. Never sent to the server.

| Circumstance | What happens |
| --- | --- |
| First run of a device new to whsp | No pop-up. Seen is set to the newest release as the app starts (the web's app layout, the app's `WhatsNew`, made when Koin starts): nothing is new to someone who just arrived |
| First run on a device that signed in before the change log existed (a kept email) | Seen is set to "", before every release, so the first update's pop-up shows |
| No release listed yet | Seen is set to "", so the first release shows once it's cut |
| The app opened after an update with a `notable` item | The sheet, once the inbox is on screen (after unlock). Opened from the launcher or brought back from the background alike |
| The web app's first visit after a release with a `notable` item | The dialog, over the inbox |
| An update with only fixes, or nothing for this client | No pop-up. The page lists it; Settings shows the unread square (app) |
| Several releases skipped | One pop-up, across all of them |
| whsp opened by tapping a notification | On a phone the message opens alone and the sheet waits for the inbox; beside the inbox on a wide window it shows |
| Locked, signing in, recovering, pairing, the public site | Never. After a sign-in on a device that already had whsp, the inbox shows it |
| Closed without a choice (killed, tab closed) | It shows again next time: only a close marks it seen |
| The page opened from Settings or the footer | Marks everything seen |
| A downgrade or an older release | Nothing |
| Two tabs open | Closing it in one closes it in the others (the `storage` event) |

**Per device, on purpose:** reading it on the web doesn't clear the app's, as each lists different changes.

## Writing an item

One sentence, second person, what you can now do or what stopped going wrong: never a commit subject, a ticket or an internal
name. A change you can't see (a refactor, a test) isn't listed. `notable` is for what changes how you use whsp; a fix is notable
only when people were stuck. The item, in every locale, goes in with the change that makes it, like the `PLAN.md` tick;
translated as the rest of the copy is, with `docs/GLOSSARY.md`'s terms.

## Open

- The translations are a model's, checked against the glossary and the shipped copy; a fluent reader hasn't reviewed them
  (LOCALISATION.md asks for one before a release).
- The web bundles every locale's sentences for every release: if the list grows long, keep the newest few releases there.
- The CLI: `whsp --version` could end with "What's new: whsp.dev/changes" if the page is ever public. Not planned.
