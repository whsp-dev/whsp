#!/bin/sh
# Builds the release archive the Homebrew formula installs (tap whsp-dev/homebrew-whsp, formula whsp): the CLI only, as
# build/dist/whsp-<version>-macos-arm64.tar.gz (bin/whsp, LICENSE and THIRD-PARTY-LICENCES.txt), then prints its sha256.
# whsp-server isn't packaged.
# Usage: scripts/dist.sh <version>, like 0.1.0.
cd "$(dirname "$0")/.." || exit 1
version="${1:-}"
case "$version" in
    [0-9]*.[0-9]*.[0-9]*) ;;
    *) echo "usage: scripts/dist.sh <version>, like 0.1.0" >&2; exit 2 ;;
esac

./gradlew :cli:linkReleaseExecutableMacosArm64 :cli:thirdPartyLicencesMacosArm64 --console=plain -q || exit 1

name="whsp-$version-macos-arm64"
out="build/dist"
stage="$out/$name"
rm -rf "$stage" "$out/$name.tar.gz" "$out/$name.tar.gz.sha256"
mkdir -p "$stage/bin" || exit 1
cp cli/build/bin/macosArm64/releaseExecutable/whsp.kexe "$stage/bin/whsp" || exit 1
cp LICENSE "$stage/LICENSE" || exit 1
cp cli/build/licences/macosArm64/THIRD-PARTY-LICENCES.txt "$stage/THIRD-PARTY-LICENCES.txt" || exit 1

# No AppleDouble files or extended attributes, and no local user or group names in the archive.
COPYFILE_DISABLE=1 tar -czf "$out/$name.tar.gz" --no-mac-metadata --uid 0 --gid 0 --uname root --gname wheel \
    -C "$out" "$name" || exit 1
rm -rf "$stage"
(cd "$out" && shasum -a 256 "$name.tar.gz" > "$name.tar.gz.sha256") || exit 1
cat "$out/$name.tar.gz.sha256"
