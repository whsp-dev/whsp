#!/bin/sh
# Fetches libsqlite3 for the Linux targets so a Mac can link them (SQLDelight's native driver links the system SQLite, and a Mac
# has none for Linux). Debian 12's package, checked against a pinned hash, unpacked to build/linux-libs/<target>/libsqlite3.so.
# The server then needs libsqlite3 3.40 or newer on the machine it runs on (Debian 12 / Raspberry Pi OS Bookworm have it).
cd "$(dirname "$0")/.." || exit 1
VERSION="3.40.1-2+deb12u2"
BASE="https://deb.debian.org/debian/pool/main/s/sqlite3"
fetch() { # target, Debian architecture, library directory in the package, sha256
    dir="build/linux-libs/$1"
    [ -f "$dir/libsqlite3.so" ] && return 0
    work=$(mktemp -d) || exit 1
    deb="libsqlite3-0_${VERSION}_$2.deb"
    curl -fsSL -o "$work/$deb" "$BASE/$deb" || exit 1
    [ "$(shasum -a 256 "$work/$deb" | cut -d' ' -f1)" = "$4" ] || { echo "$deb: hash mismatch" >&2; exit 1; }
    (cd "$work" && ar x "$deb" && tar xf data.tar.* ) || exit 1
    mkdir -p "$dir"
    cp "$work/usr/lib/$3/libsqlite3.so.0" "$dir/libsqlite3.so"
    rm -rf "$work"
}
fetch linuxX64 amd64 x86_64-linux-gnu a8d78b40e9b4e422224aeebfe0e4dfc243f6acf3532490b0c05480d4283d41e2
fetch linuxArm64 arm64 aarch64-linux-gnu a690f7f2aa6435bd1fd7cbbd2216acb9acbb8c48c9721f2c195766375439eb13
