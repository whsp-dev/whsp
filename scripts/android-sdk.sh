#!/bin/sh
# Prints the Android SDK the build would use, or nothing and exit 1 when there is none. It looks where settings.gradle.kts does
# (ANDROID_HOME, ANDROID_SDK_ROOT, then sdk.dir in local.properties), so scripts/lint.sh and scripts/check.sh know whether the
# mobile modules are in the build.
cd "$(dirname "$0")/.." || exit 1
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
if [ -z "$sdk" ] && [ -f local.properties ]; then
    sdk=$(sed -n 's/^sdk\.dir=//p' local.properties | tail -n 1)
fi
if [ -n "$sdk" ] && [ -d "$sdk" ]; then
    echo "$sdk"
    exit 0
fi
exit 1
