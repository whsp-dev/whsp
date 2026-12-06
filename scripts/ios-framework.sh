#!/bin/sh
# A Kotlin module as a static framework for the iPhone app's Xcode build (mobile/iosApp/project.yml): scripts/ios-framework.sh MODULE
#   MODULE  the Gradle module: :mobile:shared (WhspShared, the app's) or :mobile:push (WhspPush, the notification extension's)
# Run by a build phase of the target that links it, for the SDK and configuration Xcode is building. Xcode's phases don't get the
# shell's setup, so Java and the Android SDK (mobile/ is in the Gradle build only where one is found: settings.gradle.kts) are
# looked for where they usually are when they aren't set.
set -e
if [ $# -ne 1 ]; then
    echo "usage: scripts/ios-framework.sh MODULE"
    exit 2
fi
if [ -z "$JAVA_HOME" ]; then
    JAVA_HOME=$(/usr/libexec/java_home 2> /dev/null || true)
    for jbr in "/Applications/Android Studio.app/Contents/jbr/Contents/Home" "$HOME/Applications/Android Studio.app/Contents/jbr/Contents/Home"; do
        if [ -z "$JAVA_HOME" ] && [ -d "$jbr" ]; then JAVA_HOME=$jbr; fi
    done
    export JAVA_HOME
fi
if [ -z "$ANDROID_HOME" ] && [ -d "$HOME/Library/Android/sdk" ]; then export ANDROID_HOME="$HOME/Library/Android/sdk"; fi
cd "$(dirname "$0")/.."
./gradlew "$1:embedAndSignAppleFrameworkForXcode" --console=plain
