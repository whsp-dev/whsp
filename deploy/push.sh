#!/bin/sh
# Builds whsp-server and the web app for one Linux target and installs them on a machine over SSH:
#
#   deploy/push.sh user@host arm64|x64 [--start]
#
# Refuses uncommitted changes and a branch other than main, so what runs is always a commit. Tags it server/<UTC date>.<n> once
# the install worked (and pushes the tag when there is an origin). Asks for the sudo password on the machine.
set -eu

[ $# -ge 2 ] || { echo "usage: deploy/push.sh user@host arm64|x64 [--start]" >&2; exit 1; }
target=$1
case $2 in
    arm64) gradle_target=LinuxArm64 dir=linuxArm64 ;;
    x64) gradle_target=LinuxX64 dir=linuxX64 ;;
    *) echo "the architecture is arm64 or x64" >&2; exit 1 ;;
esac
cd "$(dirname "$0")/.."

die() { echo "not deploying: $1" >&2; exit 1; }
[ -z "$(git status --porcelain --untracked-files=no)" ] || die "the working tree has uncommitted changes"
[ -z "$(git ls-files --others --exclude-standard -- core server web/src protocol)" ] || die "there are untracked files in the build"
[ "$(git rev-parse --abbrev-ref HEAD)" = main ] || die "this is not the main branch"
day=$(date -u +%Y.%m.%d)
number=$(( $(git tag -l "server/$day.*" | sed 's/.*\.//' | sort -n | tail -1 | grep . || echo 0) + 1 ))
release=$day.$number
echo "Deploying whsp-server $release ($(git rev-parse --short=7 HEAD))"

(cd web && npm run build)
./gradlew ":server:linkReleaseExecutable$gradle_target"
stage=whsp-deploy
# $stage is a fixed local name, meant to expand here.
# shellcheck disable=SC2029
ssh "$target" "rm -rf $stage && mkdir -p $stage"
scp -q "server/build/bin/$dir/releaseExecutable/whsp-server.kexe" deploy/install.sh deploy/whsp.service deploy/whsp.env.example "$target:$stage/"
scp -qr web/build "$target:$stage/web"
ssh -t "$target" "cd $stage && sudo sh ./install.sh whsp-server.kexe web ${3:-}"
git tag "server/$release"
if git remote get-url origin >/dev/null 2>&1; then git push -q origin "refs/tags/server/$release"; fi
echo "Deployed whsp-server $release"
