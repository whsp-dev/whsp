#!/bin/sh
# Builds the whsp bridge's Docker image (deploy/bridge/Dockerfile, docs/BRIDGE.md): links the CLI for Linux on this machine,
# stages it and its third-party licences in build/docker and builds the image there with docker buildx.
#
#   scripts/bridge-image.sh                 This machine's architecture, loaded into Docker as whsp-bridge:dev
#   scripts/bridge-image.sh --push <image>  linux/amd64 and linux/arm64, pushed as <image> (like ghcr.io/acme/whsp-bridge:0.1.0)
cd "$(dirname "$0")/.." || exit 1

usage() {
    echo "usage: scripts/bridge-image.sh [--push <image>]" >&2
    exit 2
}

image="whsp-bridge:dev"
push=""
case "${1:-}" in
    "") ;;
    --push)
        [ -n "${2:-}" ] || usage
        image=$2
        push=1
        ;;
    *) usage ;;
esac
command -v docker >/dev/null 2>&1 || { echo "bridge-image: docker isn't installed" >&2; exit 1; }

./gradlew :cli:linkReleaseExecutableLinuxX64 :cli:linkReleaseExecutableLinuxArm64 :cli:thirdPartyLicencesLinuxX64 \
    :cli:thirdPartyLicencesLinuxArm64 --console=plain -q || exit 1
stage=build/docker
rm -rf "$stage"
mkdir -p "$stage" || exit 1
cp cli/build/bin/linuxX64/releaseExecutable/whsp.kexe "$stage/whsp-amd64" || exit 1
cp cli/build/bin/linuxArm64/releaseExecutable/whsp.kexe "$stage/whsp-arm64" || exit 1
mkdir -p "$stage/doc-amd64" "$stage/doc-arm64" || exit 1
cp LICENSE cli/build/licences/linuxX64/THIRD-PARTY-LICENCES.txt "$stage/doc-amd64/" || exit 1
cp LICENSE cli/build/licences/linuxArm64/THIRD-PARTY-LICENCES.txt "$stage/doc-arm64/" || exit 1

revision=$(git rev-parse --short=7 HEAD) || exit 1
if [ -n "$push" ]; then
    docker buildx build --platform linux/amd64,linux/arm64 --label "org.opencontainers.image.revision=$revision" \
        -f deploy/bridge/Dockerfile -t "$image" --push "$stage" || exit 1
else
    docker buildx build --label "org.opencontainers.image.revision=$revision" \
        -f deploy/bridge/Dockerfile -t "$image" --load "$stage" || exit 1
fi
echo "Built $image"
