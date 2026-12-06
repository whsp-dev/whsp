#!/bin/sh
# Builds the CLI's release archives (whsp-server isn't packaged), one per target, into build/dist:
#   whsp-<version>-macos-arm64.tar.gz    the Homebrew formula's (tap whsp-dev/homebrew-whsp, formula whsp)
#   whsp-<version>-linux-x64.tar.gz      the Linux packages' (PLAN R8)
#   whsp-<version>-linux-arm64.tar.gz
# Each holds whsp-<version>-<target>/ with bin/whsp, LICENSE and THIRD-PARTY-LICENCES.txt; a .sha256 beside each, and
# SHA256SUMS for them all, and for the Android APK (whsp-<version>-android.apk) if `fastlane android play_apk` saved it here.
# The version is whsp.version in gradle.properties, the one whsp --version prints.
# The macOS binary is signed with a Developer ID (hardened runtime, secure timestamp) and notarised by Apple, so Gatekeeper runs
# it whether a browser, curl or Homebrew fetched it; a bare binary can't hold a stapled ticket, so Gatekeeper checks online.
# WHSP_SIGN_IDENTITY picks the certificate (default: the keychain's "Developer ID Application"), WHSP_NOTARY_PROFILE the
# notarytool keychain profile (default macOS-Notary, shared with the owner's other Mac apps; `xcrun notarytool
# store-credentials` makes one). WHSP_NOTARISE=0 signs without notarising, for a build that isn't released.
# Usage: scripts/dist.sh
cd "$(dirname "$0")/.." || exit 1
version=$(sed -n 's/^whsp\.version=//p' gradle.properties)
case "$version" in
    [0-9]*.[0-9]*.[0-9]*) ;;
    *) echo "dist: no whsp.version in gradle.properties" >&2; exit 1 ;;
esac

./gradlew :cli:linkReleaseExecutableMacosArm64 :cli:linkReleaseExecutableLinuxX64 :cli:linkReleaseExecutableLinuxArm64 \
    :cli:thirdPartyLicencesMacosArm64 :cli:thirdPartyLicencesLinuxX64 :cli:thirdPartyLicencesLinuxArm64 --console=plain -q || exit 1

out="build/dist"
mkdir -p "$out" || exit 1
rm -f "$out/whsp-$version-"*.tar.gz "$out/whsp-$version-"*.tar.gz.sha256 "$out/SHA256SUMS"

# notarise <binary> <archive name>: sign, then wait for Apple's verdict; anything but Accepted stops the release.
notarise() {
    codesign --force --options runtime --timestamp --sign "${WHSP_SIGN_IDENTITY:-Developer ID Application}" "$1" || return 1
    codesign --verify --strict --verbose=1 "$1" || return 1
    [ "${WHSP_NOTARISE:-1}" = 0 ] && return 0
    zip="$out/$2-notary.zip"
    log="$out/$2-notary.json"
    ditto -c -k --keepParent "$1" "$zip" || return 1
    xcrun notarytool submit "$zip" --keychain-profile "${WHSP_NOTARY_PROFILE:-macOS-Notary}" --wait --output-format json > "$log"
    rm -f "$zip"
    if ! grep -q '"status":"Accepted"' "$log"; then
        echo "dist: notarisation wasn't accepted (xcrun notarytool log <id> says why):" >&2
        cat "$log" >&2
        return 1
    fi
    rm -f "$log"
}

# pack <Kotlin target> <archive suffix> <group name>
pack() {
    name="whsp-$version-$2"
    stage="$out/$name"
    rm -rf "$stage"
    mkdir -p "$stage/bin" || exit 1
    cp "cli/build/bin/$1/releaseExecutable/whsp.kexe" "$stage/bin/whsp" || exit 1
    chmod 755 "$stage/bin/whsp" || exit 1
    if [ "$1" = macosArm64 ]; then notarise "$stage/bin/whsp" "$name" || exit 1; fi
    cp LICENSE "$stage/LICENSE" || exit 1
    cp "cli/build/licences/$1/THIRD-PARTY-LICENCES.txt" "$stage/THIRD-PARTY-LICENCES.txt" || exit 1
    # No AppleDouble files or extended attributes, and no local user or group names in the archive.
    COPYFILE_DISABLE=1 tar -czf "$out/$name.tar.gz" --no-mac-metadata --no-xattrs --uid 0 --gid 0 --uname root --gname "$3" \
        -C "$out" "$name" || exit 1
    rm -rf "$stage"
    (cd "$out" && shasum -a 256 "$name.tar.gz" > "$name.tar.gz.sha256") || exit 1
}

pack macosArm64 macos-arm64 wheel
pack linuxX64 linux-x64 root
pack linuxArm64 linux-arm64 root

# With the Android APK too when fastlane's play_apk has put it here.
(cd "$out" && cat whsp-"$version"-*.sha256 > SHA256SUMS) || exit 1
cat "$out/SHA256SUMS"
