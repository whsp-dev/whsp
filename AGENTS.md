# Working on whsp

Zero-knowledge E2EE push notifications (an ntfy.sh alternative). Kotlin Multiplatform `core/`, Kotlin/Native `server/` and `cli/`,
SvelteKit `web/`. Start with `HANDOFF.md` if it exists (private, git-excluded: where things stand), then `PLAN.md` (what's next).
When they disagree with `git log --oneline -20`, the commits win: say so and fix the doc.

## Keep the context small

- Never read whole: `docs/PROTOCOL.md`, `docs/ARCHITECTURE.md`, `protocol/test-vectors.json`. `grep -n '^#'` for headings, then read
  only the section you need.
- `docs/ARCHITECTURE.md`: the security model, modules and design system. `docs/PROTOCOL.md`: wire format, routes, errors, settings.

## Rules that protect the product

- The server never sees plaintext, passwords, `vault_data_key` or any decryption key. A change that would let it is wrong, whatever
  the convenience.
- A wire change (format, route, crypto parameter) updates `docs/PROTOCOL.md` and, for crypto, `protocol/test-vectors.json`, in the
  same commit. Only `core/` implements the crypto in Kotlin; `web/` mirrors it with WebCrypto and must pass the same vectors.
- New crypto uses only what WebCrypto has natively (P-256 ECDH, HKDF-SHA256, AES-256-GCM, PBKDF2-SHA256).

## Checks before committing

- `scripts/lint.sh` (`--fix` rewrites formatting first): ktlint, detekt, shellcheck, and a scan for the names in
  `.git/info/private-names` (local only). The compiler treats warnings as errors.
- `./gradlew :core:jvmTest :core:macosArm64Test :server:macosArm64Test`. Always `./gradlew`, never a system Gradle.
- Platform code (`expect`/`actual`, `platform.posix`, cinterop) also compiles Linux:
  `./gradlew :server:compileKotlinLinuxX64 :server:compileKotlinLinuxArm64 :cli:compileKotlinLinuxX64`.
- Docs-only changes: a diff review, no builds.
- Review the staged diff: nothing the change doesn't need, regenerated files above all.

## Commits

- Only commit when asked. Conventional Commits `type(scope): subject`: types `feat` `fix` `refactor` `perf` `test` `docs` `build`
  `ci` `chore`; scopes `core` `server` `cli` `web` `build` `docs`, none when a change spans several. Subject imperative, lower case,
  72 characters at most; a body says why.
- One logical change per commit, with its tests and docs. Formatting apart from behaviour.
- `TZ=UTC git commit`. No `Co-Authored-By`, tool trailers or AI attribution anywhere.
- No personal names, emails, paths, hosts or addresses in files: use stand-ins (`example.com`, `acme`, `192.168.1.20`).
- Breaking a wire format: `!` after the scope and a `BREAKING CHANGE:` line.

## Docs are part of done

- A finished `PLAN.md` item is ticked or removed in the same commit as the code; new work found along the way goes in as an item.
- Behaviour changes update the doc that owns the fact (`PROTOCOL.md` for the wire, `README.md` for running it) in the same commit.
- Before ending a session with unfinished work, rewrite `HANDOFF.md` (never `git add` it; under 4 KB): what isn't done or wasn't
  checked, and hazards. Not a history: that's `git log`.

## Code conventions

- **Errors:** throw `ApiException(status, code, message)` or `badRequest` / `unauthorized` / `forbidden` / `notFound` /
  `conflict` with `(code, message)`. The code is a literal from the Errors table in `docs/PROTOCOL.md`; a new one goes in that
  table in the same commit (`ApiConventionsTest` checks). Validation lives in the services (`AuthService`, `PairingService`,
  `RelayStore`); a route only turns HTTP into a call. Anything unexpected is a 500 whose message carries only the request id.
- **Cancellation:** a broad catch in suspending code rethrows `CancellationException` first; never `runCatching` around a suspending
  call. A broad catch carries `@Suppress("TooGenericExceptionCaught")` and a comment saying why.
- **detekt:** changes to defaults go in `config/detekt.yml` with the reason; an in-code suppression has a comment.
- **Settings** only from `WHSP_*`, read once in `ServerConfig.fromEnvironment`.
- **Storage:** SQLite through SQLDelight, schema in `server/src/commonMain/sqldelight`. Free to change until the first release; after
  it, numbered `.sqm` migrations with an upgrade test.
- **Times** are epoch milliseconds, `_at_ms` on the wire.
- **Logs** never carry tokens, keys, emails, bodies, query strings or client addresses; log server-made ids and exception classes.

## Tests

- `kotlin.test` and Ktor `testApplication`; no mocking library. Pass fakes through constructors (`Clock`, `CaptchaVerifier`).
  Helpers in `server/src/nativeTest/.../TestSupport.kt` (`withServer`, `testAccount`).
- Backticked lower-case sentences, no commas (`` `an expired pairing revokes the cli token it never delivered` ``). Kotlin/Native
  rejects `.` `:` `/` `[` `]` `<` `>` in names.
- Tests leave nothing behind: unique in-memory database names, temp folders deleted in `finally`.
- `protocol/test-vectors.json` is checked on every run and rewritten only by `WHSP_UPDATE_VECTORS=1 ./gradlew :core:jvmTest`.
