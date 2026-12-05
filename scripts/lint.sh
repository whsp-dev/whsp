#!/bin/sh
# Checks the Kotlin (ktlint for style, detekt for structure), the shell scripts (shellcheck) and the tracked files for private
# names, and lists any findings. With --fix, ktlint first rewrites what it can; the other findings need a person.
# The web app's checks join here once web/ has a package.json.
cd "$(dirname "$0")/.." || exit 1
LOGS="$PWD/build/logs"
mkdir -p "$LOGS"
if [ "${1:-}" = "--fix" ]; then
    ./gradlew formatKotlin --console=plain -q 2>&1 | grep -v "^WARNING" | sed "s|$PWD/||"
fi

./gradlew lintKotlin detekt --continue --console=plain > "$LOGS/lint.log" 2>&1
kotlin=$?
grep -E "Lint error|^e: |\.kt:[0-9]+" "$LOGS/lint.log" | sed "s|$PWD/||; s|^e: ||"
if [ $kotlin -ne 0 ] && ! grep -qE "Lint error|^e: |\.kt:[0-9]+" "$LOGS/lint.log"; then
    grep -E "What went wrong" -A3 "$LOGS/lint.log"
fi

shellcheck -x -P SCRIPTDIR scripts/*.sh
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

if [ $kotlin -eq 0 ] && [ $shell -eq 0 ] && [ $private -eq 0 ]; then
    echo "lint: clean (ktlint, detekt, shellcheck, private names)"
    exit 0
fi
echo "lint: findings above"
exit 1
