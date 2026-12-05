#!/bin/sh
# Builds the release archive the Homebrew formula installs (tap whsp-dev/homebrew-whsp, formula whsp): the CLI (whsp), the relay
# daemon (whsp-server) and the web app it serves, as build/dist/whsp-<version>-macos-arm64.tar.gz, then prints its sha256.
# Usage: scripts/dist.sh <version>, like 0.1.0. Needs web/node_modules: (cd web && npm ci) once.
cd "$(dirname "$0")/.." || exit 1
version="${1:-}"
case "$version" in
    [0-9]*.[0-9]*.[0-9]*) ;;
    *) echo "usage: scripts/dist.sh <version>, like 0.1.0" >&2; exit 2 ;;
esac
[ -d web/node_modules ] || { echo "web: no node_modules, run (cd web && npm ci) first" >&2; exit 1; }

./gradlew :cli:linkReleaseExecutableMacosArm64 :server:linkReleaseExecutableMacosArm64 --console=plain -q || exit 1
mkdir -p build/logs
(cd web && npm run build --silent) > build/logs/dist-web.log 2>&1 || { cat build/logs/dist-web.log; exit 1; }

name="whsp-$version-macos-arm64"
out="build/dist"
stage="$out/$name"
rm -rf "$stage" "$out/$name.tar.gz" "$out/$name.tar.gz.sha256"
mkdir -p "$stage/bin" "$stage/share/whsp" || exit 1
cp cli/build/bin/macosArm64/releaseExecutable/whsp.kexe "$stage/bin/whsp" || exit 1
cp server/build/bin/macosArm64/releaseExecutable/whsp-server.kexe "$stage/bin/whsp-server" || exit 1
cp -R web/build "$stage/share/whsp/web" || exit 1

# No AppleDouble files or extended attributes, and no local user or group names in the archive.
COPYFILE_DISABLE=1 tar -czf "$out/$name.tar.gz" --no-mac-metadata --uid 0 --gid 0 --uname root --gname wheel \
    -C "$out" "$name" || exit 1
rm -rf "$stage"
(cd "$out" && shasum -a 256 "$name.tar.gz" > "$name.tar.gz.sha256") || exit 1
cat "$out/$name.tar.gz.sha256"
