#!/bin/sh
# Every check, in order, stopping at the first that fails: lint (Kotlin, shell scripts, private names), the Kotlin tests (the
# schema's migration check with them), the Linux compiles (the client, the server and the CLI), the Android app and the client's
# Android build where an Android SDK is found (their builds, unit tests and screenshot tests; skipped with a line saying so
# elsewhere), on a Mac with Xcode the iOS steps (the protocol vectors on an iOS simulator, the app's Kotlin framework and the
# app itself with its tests; skipped with a line saying so elsewhere), the web app's checks (npm run check) and its browser tests
# (npm run e2e; --quick skips them). One line per step; each step's output is in build/logs/check-<step>.log, and a failed one's
# end is printed.
cd "$(dirname "$0")/.." || exit 1
LOGS="$PWD/build/logs"
mkdir -p "$LOGS"

quick=0
for arg in "$@"; do
    case "$arg" in
        --quick) quick=1 ;;
        *)
            echo "usage: scripts/check.sh [--quick]"
            exit 2
            ;;
    esac
done

# The Kotlin/Native target the tests run on here.
case "$(uname -s)-$(uname -m)" in
    Darwin-arm64) host=macosArm64 ;;
    Linux-x86_64) host=linuxX64 ;;
    Linux-aarch64) host=linuxArm64 ;;
    *)
        echo "check: no Kotlin/Native target runs on $(uname -s)-$(uname -m)"
        exit 1
        ;;
esac

# step NAME COMMAND...: runs COMMAND with its output in the step's log, and says in one line how it went.
step() {
    name=$1
    shift
    log="$LOGS/check-$name.log"
    started=$(date +%s)
    if "$@" > "$log" 2>&1; then
        echo "ok    $name ($(($(date +%s) - started)) s)"
    else
        echo "FAIL  $name ($(($(date +%s) - started)) s), log: build/logs/check-$name.log"
        tail -n 40 "$log"
        exit 1
    fi
}

kotlin_tests() {
    ./gradlew :core:jvmTest ":core:${host}Test" ":client:${host}Test" ":server:${host}Test" ":cli:${host}Test" --console=plain
}

linux_compiles() {
    ./gradlew :client:compileKotlinLinuxX64 :client:compileKotlinLinuxArm64 :server:compileKotlinLinuxX64 :server:compileKotlinLinuxArm64 \
        :cli:compileKotlinLinuxX64 :cli:compileKotlinLinuxArm64 --console=plain
}

# The Android app: the debug build (the component catalogue), the unit tests and the screenshot tests, which compare every
# component against the images in mobile/shared/src/androidHostTest/screenshots (Roborazzi, on the JVM; no device). Also the shared
# client's Android build and its unit tests on the JVM.
android() {
    ./gradlew :mobile:androidApp:assembleDebug :mobile:androidApp:testDebugUnitTest :mobile:shared:verifyRoborazziAndroidHostTest \
        :client:assembleAndroidMain :client:testAndroidHostTest --console=plain
}

# The protocol's test vectors on iOS: core's tests on a simulator (IosTestVectorsTest, docs/IOS.md). Needs Xcode and an iPhone
# simulator; no Android SDK.
ios_vectors() {
    ./gradlew :core:iosSimulatorArm64Test --console=plain
}

# The iPhone app (mobile/iosApp): mobile/shared compiled for a phone and linked as the simulator's framework, mobile/push (what
# its Notification Service Extension runs) compiled for a phone and tested on a simulator, then the app and the extension built
# for the simulator (signed to run locally) and the XCTests run there (scripts/ios.sh). No development team is needed. mobile/ is in the Gradle
# build only where an Android SDK is found (settings.gradle.kts), so these need one too.
ios_app() {
    ./gradlew :mobile:shared:compileKotlinIosArm64 :mobile:shared:linkDebugFrameworkIosSimulatorArm64 \
        :mobile:push:compileKotlinIosArm64 :mobile:push:iosSimulatorArm64Test --console=plain &&
        scripts/ios.sh build && scripts/ios.sh test
}

# Subshells, so the cd stays inside them.
web_check() (cd web && npm run check)
web_e2e() (cd web && npm run e2e)

step lint scripts/lint.sh --no-web
step kotlin-tests kotlin_tests
step linux-compiles linux_compiles
if scripts/android-sdk.sh > /dev/null; then
    step android android
else
    echo "skip  android (no Android SDK: ANDROID_HOME, ANDROID_SDK_ROOT or sdk.dir in local.properties)"
fi
if [ "$(uname -s)" = Darwin ] && xcrun --find xcodebuild > /dev/null 2>&1; then
    step ios-vectors ios_vectors
    if ! scripts/android-sdk.sh > /dev/null; then
        echo "skip  ios-app (no Android SDK: mobile/ is left out of the Gradle build)"
    elif ! command -v xcodegen > /dev/null; then
        echo "skip  ios-app (no XcodeGen: brew install xcodegen)"
    else
        step ios-app ios_app
    fi
else
    echo "skip  ios-vectors, ios-app (no Xcode)"
fi
step web-check web_check
if [ $quick -eq 1 ]; then
    echo "skip  web-e2e (--quick)"
    echo "check: passed, browser tests skipped"
else
    step web-e2e web_e2e
    echo "check: everything passed"
fi
