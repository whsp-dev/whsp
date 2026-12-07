#!/bin/sh
# Checks the Kotlin (ktlint for style, detekt for structure, Android lint for the app where an Android SDK is found), the web app
# (svelte-check, Prettier, ESLint, Vitest), the generated tokens and icons (up to date with their sources), the shell scripts
# (shellcheck) and the tracked files for private names, and lists any findings. With --fix, the generators, ktlint, Prettier and
# ESLint first rewrite what they can; the other findings need a person. --no-web leaves the web app out (scripts/check.sh checks
# it in a step of its own).
cd "$(dirname "$0")/.." || exit 1
LOGS="$PWD/build/logs"
mkdir -p "$LOGS"
fix=0
check_web=1
for arg in "$@"; do
    case "$arg" in
        --fix) fix=1 ;;
        --no-web) check_web=0 ;;
        *)
            echo "usage: scripts/lint.sh [--fix] [--no-web]"
            exit 2
            ;;
    esac
done
if [ $fix -eq 1 ]; then
    node scripts/sync-tokens.mjs > /dev/null
    node scripts/sync-changelog.mjs > /dev/null
    if [ -d web/node_modules ]; then node scripts/sync-icons.mjs > /dev/null; fi
    ./gradlew formatKotlin --console=plain -q 2>&1 | grep -v "^WARNING" | sed "s|$PWD/||"
    if [ $check_web -eq 1 ] && [ -d web/node_modules ]; then (cd web && npm run fix --silent > /dev/null); fi
fi

# ktlint and detekt run on every module in the build; the Android app's modules are in it only where an Android SDK is found
# (settings.gradle.kts), and then Android lint checks the app too.
android_lint=""
if scripts/android-sdk.sh > /dev/null; then
    android_lint=":mobile:androidApp:lintDebug"
else
    echo "android: no Android SDK (ANDROID_HOME, ANDROID_SDK_ROOT or local.properties), mobile/ not checked"
fi
# shellcheck disable=SC2086 # $android_lint is one task name or nothing.
./gradlew lintKotlin detekt $android_lint --continue --console=plain > "$LOGS/lint.log" 2>&1
kotlin=$?
grep -E "Lint error|^e: |\.kt:[0-9]+|: (Error|Warning): " "$LOGS/lint.log" | sed "s|$PWD/||; s|^e: ||" | awk '!seen[$0]++'
if [ $kotlin -ne 0 ] && ! grep -qE "Lint error|^e: |\.kt:[0-9]+|: (Error|Warning): " "$LOGS/lint.log"; then
    grep -E "What went wrong" -A3 "$LOGS/lint.log"
fi

# The web app: typecheck, formatting, ESLint and Vitest, the crypto in Chromium and WebKit included (`npm run check`); the page
# tests are `npm run e2e`.
web=0
if [ $check_web -eq 1 ] && [ -f web/package.json ]; then
    if [ -d web/node_modules ]; then
        (cd web && npm run check --silent)
        web=$?
    else
        echo "web: no node_modules, run (cd web && npm ci) first"
        web=1
    fi
fi

# The generated files: tokens.css and Tokens.kt from design/tokens.json, the change log's from changelog/ (which also checks every
# locale has every sentence), the app's Lucide icons from the web's package.
generated=0
node scripts/sync-tokens.mjs --check || generated=1
node scripts/sync-changelog.mjs --check || generated=1
if [ -d web/node_modules ]; then
    node scripts/sync-icons.mjs --check || generated=1
else
    echo "icons: no web/node_modules, Lucide.kt not checked"
fi

shellcheck -x -P SCRIPTDIR scripts/*.sh deploy/*.sh deploy/demo/*.sh
shell=$?

# Names that must never be in a tracked file (people, employers, machines), one extended regex per line, in a file git never
# shares: .git/info/private-names. New files are scanned before they're staged; ignored ones (HANDOFF.md) never are. In a
# worktree .git is a file, so the list is found through the common git directory every worktree shares.
private=0
names="$(git rev-parse --git-common-dir)/info/private-names"
if [ -s "$names" ]; then
    if git grep --untracked -n -i -I -E -f "$names" -- . ':!gradlew' ':!gradlew.bat'; then
        echo "private names above: replace them with stand-ins (example.com, acme)"
        private=1
    fi
fi

if [ $kotlin -eq 0 ] && [ $web -eq 0 ] && [ $generated -eq 0 ] && [ $shell -eq 0 ] && [ $private -eq 0 ]; then
    if [ $check_web -eq 1 ]; then
        echo "lint: clean (ktlint, detekt, ${android_lint:+Android lint, }web, generated files, shellcheck, private names)"
    else
        echo "lint: clean (ktlint, detekt, ${android_lint:+Android lint, }generated files, shellcheck, private names; web not checked)"
    fi
    exit 0
fi
echo "lint: findings above"
exit 1
