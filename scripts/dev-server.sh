#!/bin/sh
# The development server every debug build talks to: whsp-server on http://localhost:8080 with the web app, its data kept in
# build/dev-server, Turnstile's test keys (the human check always passes) and the dev account below, signed up the first time.
# An Android device or emulator attached gets `adb reverse`, so its localhost:8080 is this machine's. Already running (this
# script, or any whsp-server on 8080), it only makes sure of the account and the reverse. Ctrl-C stops the server it started.
#
# The dev account is for this local server only: never use these values anywhere real.
DEV_EMAIL=dev@example.com
DEV_PASSWORD=whsp-dev-password-8080
PORT=8080

cd "$(dirname "$0")/.." || exit 1
SERVER=http://localhost:$PORT
BIN=server/build/bin/macosArm64/releaseExecutable/whsp-server.kexe
ACCOUNT=cli/build/bin/macosArm64/devAccountDebugExecutable/whsp-dev-account.kexe

up() { curl -fsS "$SERVER/v1/config" > /dev/null 2>&1; }

echo "dev-server: building whsp-server and the dev account tool"
./gradlew -q :server:linkReleaseExecutableMacosArm64 :cli:linkDevAccountDebugExecutableMacosArm64 2>&1 | grep -v "^warning: could not open" || true
[ -x "$BIN" ] && [ -x "$ACCOUNT" ] || { echo "dev-server: the build failed" >&2; exit 1; }
[ -d web/build ] || echo "dev-server: no web/build, so no web app at $SERVER/app (cd web && npm ci && npm run build)"

started=""
if up; then
    echo "dev-server: a server is running on $SERVER already, using it"
else
    mkdir -p build/dev-server
    WHSP_DATA_DIR=build/dev-server WHSP_WEB_DIR=web/build \
        WHSP_TURNSTILE_SITE_KEY=1x00000000000000000000AA WHSP_TURNSTILE_SECRET=1x0000000000000000000000000000000AA \
        "$BIN" --host 127.0.0.1 --port "$PORT" &
    started=$!
    trap 'kill "$started" 2> /dev/null' INT TERM EXIT
    tries=0
    until up; do
        tries=$((tries + 1))
        [ $tries -gt 50 ] && { echo "dev-server: the server didn't start" >&2; exit 1; }
        sleep 0.2
    done
fi

"$ACCOUNT" "$SERVER" "$DEV_EMAIL" "$DEV_PASSWORD" || exit 1

if command -v adb > /dev/null 2>&1; then
    for device in $(adb devices | awk 'NR > 1 && $2 == "device" { print $1 }'); do
        adb -s "$device" reverse tcp:$PORT tcp:$PORT > /dev/null && echo "dev-server: $device's localhost:$PORT is this machine's"
    done
fi

echo "dev-server: $SERVER, sign in as $DEV_EMAIL (the password is in scripts/dev-server.sh)"
[ -n "$started" ] && wait "$started"
