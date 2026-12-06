# whsp bridge (docs/BRIDGE.md) for linux/amd64 and linux/arm64. The CLI is linked on a Mac, not in here: scripts/bridge-image.sh
# stages it in build/docker as whsp-amd64 and whsp-arm64, with its third-party licences as licences-amd64.txt and licences-arm64.txt,
# and builds this with that folder as its context.
#
# Debian 13, as whsp-server runs on: the binary needs glibc 2.25 or newer, libcrypt, libz and libgcc_s (it bundles libcurl),
# and its curl finds the CA certificates where Debian keeps them.
FROM debian:13-slim

ARG TARGETARCH

# tini runs as PID 1 so docker stop's SIGTERM ends the bridge at once: the kernel ignores a signal PID 1 doesn't handle.
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates libcrypt1 libgcc-s1 tini zlib1g \
    && rm -rf /var/lib/apt/lists/*

COPY --chmod=755 whsp-${TARGETARCH} /usr/local/bin/whsp
COPY --chmod=644 licences-${TARGETARCH}.txt /usr/share/doc/whsp/THIRD-PARTY-LICENCES.txt

# Nobody: the bridge reads no files and writes none.
USER 65534:65534
EXPOSE 8090

# Arguments to docker run follow these, so --server <url> picks another relay (or set WHSP_SERVER).
ENTRYPOINT ["tini", "--", "whsp", "bridge", "--listen", "0.0.0.0:8090"]
