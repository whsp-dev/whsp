#!/bin/sh
# Builds the whsp CLI for one Linux target and installs whsp-demo with it on a machine over SSH (see DEMO.md):
#
#   deploy/demo/push.sh user@host arm64|x64
#
# It runs as the SSH user there. Asks for the sudo password on the machine.
set -eu

[ $# -eq 2 ] || { echo "usage: deploy/demo/push.sh user@host arm64|x64" >&2; exit 1; }
target=$1
case $2 in
    arm64) gradle_target=LinuxArm64 dir=linuxArm64 ;;
    x64) gradle_target=LinuxX64 dir=linuxX64 ;;
    *) echo "the architecture is arm64 or x64" >&2; exit 1 ;;
esac
cd "$(dirname "$0")/../.."

./gradlew ":cli:linkReleaseExecutable$gradle_target"
stage=whsp-demo-deploy
# $stage is a fixed local name, meant to expand here.
# shellcheck disable=SC2029
ssh "$target" "rm -rf $stage && mkdir -p $stage"
scp -q "cli/build/bin/$dir/releaseExecutable/whsp.kexe" deploy/demo/install.sh deploy/demo/whsp-demo.sh deploy/demo/whsp-demo.env.example \
    deploy/demo/whsp-demo-reset.service deploy/demo/whsp-demo-reset.timer deploy/demo/whsp-demo-heartbeat.service \
    deploy/demo/whsp-demo-heartbeat.timer "$target:$stage/"
ssh -t "$target" "cd $stage && sudo sh ./install.sh whsp.kexe"
