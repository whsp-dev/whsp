#!/bin/sh
# The iPhone app (mobile/iosApp, docs/IOS.md): scripts/ios.sh generate | build | test | device | run
#   generate  writes mobile/iosApp/Whsp.xcodeproj from project.yml (XcodeGen) and Config/Version.xcconfig from whsp.version in
#             gradle.properties; the others do it first
#   build     the Debug app for the simulator, unsigned: what scripts/check.sh runs, and needs no team
#   test      the app's XCTests (the Keychain store, and sharing it) on a simulator: WHSP_SIMULATOR names one, else the first iPhone
#   device    a signed Debug build for a phone, with the team in mobile/iosApp/Local.xcconfig (automatic signing)
#   run       build, then install and start the app on a booted simulator (or WHSP_SIMULATOR's, booted first)
# Each build runs Gradle for the Kotlin framework (the project's first build phase). Products go to build/ios.
# Debug builds talk to https://whsp.dev unless WHSP_DEBUG_SERVER is set, here or in Local.xcconfig.
cd "$(dirname "$0")/.." || exit 1
APP_DIR=mobile/iosApp
DERIVED="$PWD/build/ios"

generate() {
    command -v xcodegen > /dev/null || {
        echo "ios: XcodeGen is not installed (brew install xcodegen)"
        exit 1
    }
    version=$(sed -n 's/^whsp\.version=//p' gradle.properties)
    if [ -z "$version" ]; then
        echo "ios: no whsp.version in gradle.properties"
        exit 1
    fi
    # whsp's one version (docs/MOBILE.md, R-A3), where Xcode reads it (Config/Base.xcconfig). Not in git.
    printf '// Written by scripts/ios.sh generate from whsp.version in gradle.properties. Not in git.\nMARKETING_VERSION = %s\n' \
        "$version" > "$APP_DIR/Config/Version.xcconfig"
    (cd "$APP_DIR" && xcodegen generate --quiet)
}

# The server for Debug builds, when the environment names one.
server_setting() {
    if [ -n "$WHSP_DEBUG_SERVER" ]; then echo "WHSP_DEBUG_SERVER=$WHSP_DEBUG_SERVER"; fi
}

# WHSP_SIMULATOR's UDID or name as given, else the first available iPhone's UDID.
simulator() {
    if [ -n "$WHSP_SIMULATOR" ]; then
        echo "$WHSP_SIMULATOR"
        return
    fi
    udid=$(xcrun simctl list devices available | sed -n 's/^ *iPhone[^(]*(\([0-9A-F-]\{36\}\)).*/\1/p' | head -n 1)
    if [ -z "$udid" ]; then
        echo "ios: no iPhone simulator; make one in Xcode (Window, Devices and Simulators) or with xcrun simctl create" >&2
        exit 1
    fi
    echo "$udid"
}

xcode() {
    # shellcheck disable=SC2046 # server_setting is one word or none
    xcodebuild -project "$APP_DIR/Whsp.xcodeproj" -scheme Whsp -configuration Debug -derivedDataPath "$DERIVED" \
        $(server_setting) "$@"
}

build() { xcode -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build; }

run() {
    sim=$(simulator) || exit 1
    xcode -destination "platform=iOS Simulator,id=$sim" build || exit 1
    xcrun simctl boot "$sim" 2> /dev/null || true
    xcrun simctl install "$sim" "$DERIVED/Build/Products/Debug-iphonesimulator/whsp.app" && xcrun simctl launch "$sim" dev.whsp.app
}

test_app() {
    sim=$(simulator) || exit 1
    xcode -destination "platform=iOS Simulator,id=$sim" test
}

device() {
    if ! grep -qs '^DEVELOPMENT_TEAM *= *[A-Z0-9]' "$APP_DIR/Local.xcconfig"; then
        echo "ios: no team: copy $APP_DIR/Local.xcconfig.example to $APP_DIR/Local.xcconfig and set DEVELOPMENT_TEAM"
        exit 1
    fi
    xcode -destination 'generic/platform=iOS' -allowProvisioningUpdates build
}

case "$1" in
    generate) generate ;;
    build) generate && build ;;
    test) generate && test_app ;;
    device) generate && device ;;
    run) generate && run ;;
    *)
        echo "usage: scripts/ios.sh generate|build|test|device|run"
        exit 2
        ;;
esac
