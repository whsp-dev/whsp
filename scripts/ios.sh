#!/bin/sh
# The iPhone app (mobile/iosApp, docs/IOS.md): scripts/ios.sh generate | build | release | test | device | run | archive
#   generate  writes mobile/iosApp/Whsp.xcodeproj from project.yml (XcodeGen) and Config/Version.xcconfig from whsp.version in
#             gradle.properties; the others do it first
#   build     the Debug app for the simulator, signed to run locally (no team) so it carries its entitlements and runs: what
#             scripts/check.sh runs
#   release   the Release app for the simulator, unsigned, then a check of what a release must and must not carry: needs no team
#   test      the app's XCTests (the Keychain store, and sharing it) on a simulator: WHSP_SIMULATOR names one, else the first iPhone
#   device    a signed Debug build for a phone, with the team in mobile/iosApp/Local.xcconfig (automatic signing)
#   run       build, then install and start the app on a booted simulator (or WHSP_SIMULATOR's, booted first)
#   archive   the signed Release archive and its App Store .ipa (build/ios/whsp.xcarchive, build/ios/export/whsp.ipa), with the
#             team in Local.xcconfig. WHSP_BUILD_NUMBER is the build number (1 unless set): App Store Connect takes each once
#             per version. Uploads nothing: fastlane's ios appstore_testflight does (fastlane/Fastfile).
# Each build runs Gradle for the Kotlin framework (the project's first build phase). Products go to build/ios.
# Debug builds talk to the development server (scripts/dev-server.sh, http://localhost:8080) unless WHSP_DEBUG_SERVER is set,
# here or in Local.xcconfig.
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
    xcodebuild -project "$APP_DIR/Whsp.xcodeproj" -scheme Whsp -configuration "${CONFIGURATION:-Debug}" \
        -derivedDataPath "$DERIVED" $(server_setting) "$@"
}

require_team() {
    if ! grep -qs '^DEVELOPMENT_TEAM *= *[A-Z0-9]' "$APP_DIR/Local.xcconfig"; then
        echo "ios: no team: copy $APP_DIR/Local.xcconfig.example to $APP_DIR/Local.xcconfig and set DEVELOPMENT_TEAM"
        exit 1
    fi
}

# Signed the default way ("Sign to Run Locally", no team), like run and test: an unsigned app has no entitlements and stops at
# the Keychain on launch, and its product would sit where run installs from.
build() { xcode -destination 'generic/platform=iOS Simulator' build; }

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
    require_team
    xcode -destination 'generic/platform=iOS' -allowProvisioningUpdates build
}

release() {
    CONFIGURATION=Release xcode -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build &&
        check_release "$DERIVED/Build/Products/Release-iphonesimulator/whsp.app"
}

plist() { /usr/libexec/PlistBuddy -c "Print :$2" "$1/Info.plist" 2> /dev/null; }

# What App Store Connect would refuse, or a release must never carry, read from a built Release app ($1) and its extension:
# whsp's version, one build number, the bundle ids, the deployment target, iPhone and iPad, production push, no debug-only keys, and
# a privacy manifest in each bundle.
check_release() {
    app=$1
    appex="$app/PlugIns/WhspNotifications.appex"
    version=$(sed -n 's/^whsp\.version=//p' gradle.properties)
    failed=0
    expect() {
        if [ "$2" != "$3" ]; then
            echo "ios: release check: $1 is '$2', expected '$3'"
            failed=1
        fi
    }
    expect "the app's version" "$(plist "$app" CFBundleShortVersionString)" "$version"
    expect "the extension's version" "$(plist "$appex" CFBundleShortVersionString)" "$version"
    expect "the extension's build number" "$(plist "$appex" CFBundleVersion)" "$(plist "$app" CFBundleVersion)"
    expect "the app's bundle id" "$(plist "$app" CFBundleIdentifier)" dev.whsp.app
    expect "the extension's bundle id" "$(plist "$appex" CFBundleIdentifier)" dev.whsp.app.notifications
    expect "the extension's minimum iOS" "$(plist "$appex" MinimumOSVersion)" "$(plist "$app" MinimumOSVersion)"
    expect "the app's server" "$(plist "$app" WhspServer)" https://whsp.dev
    expect "the extension's server" "$(plist "$appex" WhspServer)" https://whsp.dev
    expect "the app's push environment" "$(plist "$app" WhspApnsEnvironment)" production
    for bundle in "$app" "$appex"; do
        # Device family 1 is iPhone and 2 is iPad: both, in the app and in its extension.
        expect "$(basename "$bundle")'s first device family" "$(plist "$bundle" UIDeviceFamily:0)" 1
        expect "$(basename "$bundle")'s second device family" "$(plist "$bundle" UIDeviceFamily:1)" 2
        for key in NSAppTransportSecurity NSLocalNetworkUsageDescription; do
            if plist "$bundle" "$key" > /dev/null; then
                echo "ios: release check: $(basename "$bundle") has the debug-only $key"
                failed=1
            fi
        done
        if ! plutil -lint -s "$bundle/PrivacyInfo.xcprivacy"; then
            echo "ios: release check: $(basename "$bundle") has no valid PrivacyInfo.xcprivacy"
            failed=1
        fi
    done
    if [ "$failed" -ne 0 ]; then exit 1; fi
    echo "ios: release check passed: $version ($(plist "$app" CFBundleVersion))"
}

archive() {
    require_team
    case "${WHSP_BUILD_NUMBER:=1}" in
        *[!0-9]* | '')
            echo "ios: WHSP_BUILD_NUMBER must be a whole number"
            exit 2
            ;;
    esac
    rm -rf "$DERIVED/whsp.xcarchive" "$DERIVED/export"
    CONFIGURATION=Release xcode -destination 'generic/platform=iOS' -archivePath "$DERIVED/whsp.xcarchive" \
        -allowProvisioningUpdates "CURRENT_PROJECT_VERSION=$WHSP_BUILD_NUMBER" archive || exit 1
    check_release "$DERIVED/whsp.xcarchive/Products/Applications/whsp.app"
    xcodebuild -exportArchive -archivePath "$DERIVED/whsp.xcarchive" -exportPath "$DERIVED/export" \
        -exportOptionsPlist "$APP_DIR/ExportOptions.plist" -allowProvisioningUpdates
}

case "$1" in
    generate) generate ;;
    build) generate && build ;;
    release) generate && release ;;
    test) generate && test_app ;;
    device) generate && device ;;
    run) generate && run ;;
    archive) generate && archive ;;
    *)
        echo "usage: scripts/ios.sh generate|build|release|test|device|run|archive"
        exit 2
        ;;
esac
