# Working on whsp

Zero-knowledge E2EE push notifications (an ntfy.sh alternative). Kotlin Multiplatform `core/` and `client/` (the API client the CLI
and the app share), Kotlin/Native `server/` and `cli/`, SvelteKit `web/`. Start with `HANDOFF.md` if it exists (private, git-excluded: where things stand), then `PLAN.md` (what's next).
When they disagree with `git log --oneline -20`, the commits win: say so and fix the doc.

## Keep the context small

- Never read whole: `docs/PROTOCOL.md`, `docs/ARCHITECTURE.md`, `protocol/test-vectors.json`. `grep -n '^#'` for headings, then read
  only the section you need.
- `docs/ARCHITECTURE.md`: the security model, modules and design system. `docs/PROTOCOL.md`: wire format, routes, errors, settings.

## Rules that protect the product

- The server never sees a sealed topic's plaintext, nor passwords, `vault_data_key` or any decryption key. A change that would let
  it is wrong, whatever the convenience. The one exception is a webhook topic's message, which the server seals as it arrives
  (`docs/ARCHITECTURE.md`, Security model 11): it keeps no plain copy and logs none of it.
- A wire change (format, route, crypto parameter) updates `docs/PROTOCOL.md` and, for crypto, `protocol/test-vectors.json`, in the
  same commit. Only `core/` implements the crypto in Kotlin; `web/` mirrors it with WebCrypto and must pass the same vectors.
- New crypto uses only what WebCrypto has natively (P-256 ECDH, HKDF-SHA256, AES-256-GCM, PBKDF2-SHA256).

## Checks before committing

- `scripts/check.sh` runs every check below in order and stops at the first failure, one line per step (logs in `build/logs/`);
  `--quick` skips the browser tests.
- Run only what the change can affect, and nothing twice: a `web/`-only change runs `npm run check` (and `npm run e2e` if a
  person sees or touches what changed), never the Kotlin, Linux or Android steps; a Kotlin change skips the web's. Once a step has
  passed, run it again only for what changed since, and only the narrowest step that covers it (a rebase or a fix unit tests
  cover doesn't rerun the browser tests). The full `scripts/check.sh` is for changes that span the modules.
- What it runs: `scripts/lint.sh` (`--fix` rewrites formatting first): ktlint, detekt, `web` (`npm run check`), shellcheck, and a
  scan for the names in `.git/info/private-names` (local only). The compiler treats warnings as errors.
- `./gradlew :core:jvmTest :core:macosArm64Test :client:macosArm64Test :server:macosArm64Test :cli:macosArm64Test` (the server's
  run the schema's migration check first). Always `./gradlew`, never a system Gradle.
- Platform code (`expect`/`actual`, `platform.posix`, cinterop) also compiles Linux: `./gradlew :client:compileKotlinLinuxX64
  :client:compileKotlinLinuxArm64 :server:compileKotlinLinuxX64 :server:compileKotlinLinuxArm64 :cli:compileKotlinLinuxX64
  :cli:compileKotlinLinuxArm64`.
- `cd web && npm run check`, then `npm run e2e` (Web, below).
- Where an Android SDK is found (`scripts/android-sdk.sh`), `mobile/` and the client's Android target are in the build: lint adds
  Android lint, and the checks build the app, run its unit tests and verify its Roborazzi screenshots
  (`recordRoborazziAndroidHostTest` after a deliberate change), and build the client for Android and run its tests on the JVM
  (`:client:testAndroidHostTest`).
- Docs-only changes: a diff review, no builds.
- Review the staged diff: nothing the change doesn't need, regenerated files above all.

## Commits

- Only commit when asked. Conventional Commits `type(scope): subject`: types `feat` `fix` `refactor` `perf` `test` `docs` `build`
  `ci` `chore`; scopes `core` `client` `server` `cli` `web` `build` `docs`, none when a change spans several. Subject imperative, lower case,
  72 characters at most; a body says why.
- One logical change per commit, with its tests and docs. Formatting apart from behaviour.
- `TZ=UTC` on every git command that writes commits (`commit`, `rebase`, `cherry-pick`, `merge`, `revert`, `am`): a rebase
  stamps a new committer date in the local zone. No `Co-Authored-By`, tool trailers or AI attribution anywhere.
- No personal names, emails, paths, hosts or addresses in files: use stand-ins (`example.com`, `acme`, `192.168.1.20`).
- Breaking a wire format: `!` after the scope and a `BREAKING CHANGE:` line.

## Docs are part of done

- A finished `PLAN.md` item is ticked or removed in the same commit as the code; new work found along the way goes in as an item.
- Behaviour changes update the doc that owns the fact (`PROTOCOL.md` for the wire, `README.md` for running it) in the same commit.
- A change a person notices adds its What's new item in the same commit: `changelog/releases.json` and a sentence in every
  `changelog/<locale>.json`, then `node scripts/sync-changelog.mjs` (`design/changelog.md`).
- Before ending a session with unfinished work, rewrite `HANDOFF.md` (never `git add` it; under 4 KB): what isn't done or wasn't
  checked, and hazards. Not a history: that's `git log`.

## Releasing the CLI

A release that changes the CLI (anything `cli/`, `client/` or `core/` builds into it since the last `v*` tag) ships everywhere
the CLI is installed from, all in the same session; a release without CLI changes skips this.

1. `scripts/dist.sh` builds the archives (`whsp.version` in `gradle.properties`); `bundle exec fastlane android play_apk` first
   adds Play's APK when the apps shipped too.
2. GitHub release `v<version>` on `whsp-dev/whsp` with the archives and `SHA256SUMS`.
3. Homebrew: in `whsp-dev/homebrew-whsp`, `Formula/whsp.rb`'s `version`, URLs and sha256s; `brew audit --strict` and
   `brew install` + `brew test` on Linux (the `homebrew/brew` image).
4. AUR: in `whsp-dev/packages`, `whsp-cli-bin` and `whsp-cli` bumped (its `AGENTS.md`, Releasing), then each folder pushed to
   `ssh://aur@aur.archlinux.org/<name>.git` with the key `~/.ssh/aur`.
5. apt and dnf: in `whsp-dev/packages`, `deb-rpm/build.sh <version>` then `deb-rpm/deploy.sh` (`pkg.whsp.dev`).
6. Check what people get: the release's files against `SHA256SUMS`, each AUR page's version, and an install from
   `pkg.whsp.dev` on Debian, Ubuntu, Fedora and Rocky Linux.
7. Only for a release that needs it (older CLIs would get something wrong; its PLAN.md item says so), once steps 2 to 6 all carry
   it: set `WHSP_MIN_CLI_VERSION` to it on whsp.dev and restart. That also stops cron jobs running an older `whsp pub`: say so in
   the release's notes.

Replacing a release's files instead (a fix to one platform's build) updates `SHA256SUMS`, the formula's sha256s and the AUR
packages' checksums (`pkgrel` + 1) the same way, and rebuilds and deploys `pkg.whsp.dev`.

## Code conventions

- **Errors:** throw `ApiException(status, code, message)` or `badRequest` / `unauthorized` / `forbidden` / `notFound` /
  `conflict` with `(code, message)`. The code is a literal from the Errors table in `docs/PROTOCOL.md`; a new one goes in that
  table in the same commit (`ApiConventionsTest` checks). Validation lives in the services (`AuthService`, `PairingService`,
  `RelayStore`); a route only turns HTTP into a call. Anything unexpected is a 500 whose message carries only the request id.
- **Cancellation:** a broad catch in suspending code rethrows `CancellationException` first; never `runCatching` around a suspending
  call. A broad catch carries `@Suppress("TooGenericExceptionCaught")` and a comment saying why.
- **detekt:** changes to defaults go in `config/detekt.yml` with the reason; an in-code suppression has a comment.
- **Settings** only from `WHSP_*`, read once in `ServerConfig.fromEnvironment`.
- **Storage:** SQLite through SQLDelight, schema in `server/src/commonMain/sqldelight`, foreign keys on. The schema is version 1,
  kept as `databases/1.db` (never regenerated) and pinned line for line by `SchemaTest`. Every change is a numbered migration in the
  same commit: `migrations/<n>.sqm` takes version n to n + 1 (`ALTER TABLE` appends, so a new column goes last in the `.sq`), the pin
  is updated, and `MigrationTest`'s data covers what it touches. The server's tests run `verifySqlDelightMigration` first.
- **Times** are epoch milliseconds, `_at_ms` on the wire.
- **Logs** never carry tokens, keys, emails, bodies, query strings or client addresses; log server-made ids and exception classes.

## Tests

- `kotlin.test` and Ktor `testApplication`; no mocking library. Pass fakes through constructors (`Clock`, `CaptchaVerifier`).
  Helpers in `server/src/nativeTest/.../TestSupport.kt` (`withServer`, `testAccount`). The CLI's end-to-end tests run the real
  server on a local port (`withRelay`, `runCli` in `cli/src/nativeTest/.../TestSupport.kt`): the test engine has no WebSockets on
  Kotlin/Native. The client's do the same (`withRelay` in `client/src/nativeTest/.../TestSupport.kt`); its `commonTest` runs on
  the JVM too, as `:client:testAndroidHostTest`.
- Backticked lower-case sentences, no commas (`` `an expired pairing revokes the cli token it never delivered` ``). Kotlin/Native
  rejects `.` `:` `/` `[` `]` `<` `>` in names.
- Tests leave nothing behind: unique in-memory database names, temp folders deleted in `finally`.
- `protocol/test-vectors.json` is checked on every run and rewritten only by `WHSP_UPDATE_VECTORS=1 ./gradlew :core:jvmTest`.
- `protocol/api-examples/` (each route's answer and each live event) is checked on every server run; `WHSP_UPDATE_EXAMPLES=1
  ./gradlew :server:macosArm64Test --tests 'dev.whsp.server.ApiExamplesTest'` rewrites the ones whose shape changed, in the same
  commit as the change.

## One product, two clients

- A change a person sees or touches (words, looks, sizes, icons, when something shows, refreshes or is disabled) lands on the web
  and the app in the same commit, or the same commit adds a `PLAN.md` item for the side that can't have it yet.
  `design/PARITY.md` has the screens on each side, the steps before committing, and the only differences kept on purpose.
- A new look, state or component goes into `design/LANGUAGE.md` in the same commit. A difference not listed in PARITY.md is a bug.

## Mobile

- `mobile/` (Compose Multiplatform, Android first) follows `docs/MOBILE.md`, Conventions: one component per file in
  `dev.whsp.ui.components.<group>`, stateless components, MVVM per feature (`XViewModel`, `XUiState`, `XRoute`, `XScreen`), and
  no text in Kotlin: every string is in `composeResources/values/strings.xml` (`HardcodedTextTest` checks).
- The components follow `design/LANGUAGE.md` and match their web twins, measured in the browser.

## Web

- SvelteKit 2 with Svelte 5 runes, adapter-static (`200.html` is the fallback `whsp-server` gives `/app`), Tailwind v4 over
  `src/lib/styles/tokens.css`, shadcn-svelte on bits-ui, Lucide. `tokens.css` (and the app's `Tokens.kt`) is written by
  `scripts/sync-tokens.mjs` from `design/tokens.json`: change the JSON and rerun it, never the output. `design/LANGUAGE.md` is the
  design language both clients follow, with the component inventory.
- Checks: `cd web && npm run check` (svelte-check with warnings as errors, Prettier, ESLint type-aware strict, Vitest: the `unit`
  project in Node and the `browser` project, the crypto tests again in Chromium and WebKit). A change to anything a person sees or
  touches (a page, component, wording, label, focus, style) also runs `npm run e2e` (Playwright: Chromium desktop and phone, and
  WebKit) before committing. `npx playwright install chromium webkit` once per machine: both need it.
- TypeScript `strict` with `noUncheckedIndexedAccess`; no `any`, no `@ts-ignore`, no non-null `!`. An ESLint disable carries a
  comment saying why. Prettier owns the formatting (`npm run fix`); don't hand-format against it.
- Dependencies at exact versions (`.npmrc` has `save-exact`), `package-lock.json` committed, `npm ci` to install. Fonts come from
  `@fontsource-variable`: nothing loads from a CDN.
- Every word a person reads is a message in `web/messages/en-GB.json` (Paraglide JS: `m.key()` from `$lib/paraglide/messages`),
  never in a template or in code, so the site and the app can be translated. `docs/LOCALISATION.md` has the rules (keys, a
  sentence per message with markup and inputs, plurals, dates, `translate="no"` for code, legal pages whole per locale) and how
  to add a locale; read it before touching copy. `src/lib/hardcodedText.test.ts` fails on words in a template, like the app's
  `HardcodedTextTest`. `src/lib/paraglide/` is generated (`npm run i18n`, and by Vite): git-ignored, never edited.
- `src/lib/crypto/` uses `crypto.subtle` alone, no crypto library. It mirrors `core` and passes `protocol/test-vectors.json`, read
  from the repo root by `vectors.test.ts`; where WebCrypto's encodings differ from Kotlin's, the web converts, the vectors never do.
  Its tests use the real WebCrypto, never a stand-in, and run in Node, Chromium and WebKit.
- Unit tests: Vitest next to the code (`x.test.ts`), named as lower-case sentences without commas (`'later tailwind utilities win
  over earlier ones'`); no mocks. Browser tests in `web/e2e/`, served from `build/` the way `whsp-server` serves it.
- One look, one component. Before styling an element, look in `src/lib/components/` and `docs/ARCHITECTURE.md` (Design system)
  and reuse what's there; a look that would appear a second time is extracted into a component first, in the same change. Never
  copy a shared piece's classes (`src/lib/conventions.test.ts` fails on a second `cursor-blink`). Things that follow text are
  sized in `em`, so they fit any size of it.
- The shipped components and the Design system win over a prototype in `design/`, which gives layout and wording. Where they
  disagree, tell the owner instead of quietly copying either.
- Check a look against its reference by measuring in the browser (computed sizes, line heights, boxes) and with full-resolution
  screenshots: a scaled-down screenshot hides the 1 px details this design is made of.
- Accessibility: every page has one `h1`, one `main`, and a name on every control (icon buttons get `aria-label`); `e2e/a11y.spec.ts`
  (the site) and `e2e/app/a11y.spec.ts` (the app, against a real `whsp-server`) run axe (WCAG 2.2 AA) on each page in both themes,
  and the keyboard specs drive them without a mouse. A new page gets its entry in the same commit.
