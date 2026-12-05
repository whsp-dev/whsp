#!/bin/sh
# Installs (or updates) whsp-server as a systemd service on this machine. Run as root, from the folder this script is in:
#
#   sudo ./install.sh <server binary> <built web app folder> [--start]
#
# Safe to run again: it replaces the binary and the web app, keeps /etc/whsp.env and the data as they are, and restarts the
# service if it is running. Without --start a first install only enables the service, so the env file can be filled in first.
set -eu

[ "$(id -u)" -eq 0 ] || { echo "run this with sudo" >&2; exit 1; }
[ $# -ge 2 ] || { echo "usage: sudo ./install.sh <server binary> <web app folder> [--start]" >&2; exit 1; }
binary=$1
web=$2
start=no
[ "${3:-}" = "--start" ] && start=yes
here=$(cd "$(dirname "$0")" && pwd)
[ -f "$binary" ] || { echo "no such binary: $binary" >&2; exit 1; }
[ -f "$web/200.html" ] || { echo "$web is not a built web app (no 200.html)" >&2; exit 1; }

id whsp >/dev/null 2>&1 || useradd --system --no-create-home --shell /usr/sbin/nologin whsp

# Owned by root, so the service can run them but not change them.
install -d -m 0755 -o root -g root /opt/whsp
install -m 0755 -o root -g root "$binary" /opt/whsp/whsp-server.kexe
rm -rf /opt/whsp/web.new
cp -R "$web" /opt/whsp/web.new
chown -R root:root /opt/whsp/web.new
chmod -R u=rwX,go=rX /opt/whsp/web.new
rm -rf /opt/whsp/web
mv /opt/whsp/web.new /opt/whsp/web

# The settings and secrets: made once from the template, then left alone.
if [ ! -e /etc/whsp.env ]; then
    install -m 0600 -o root -g root "$here/whsp.env.example" /etc/whsp.env
    echo "Made /etc/whsp.env from the template: fill it in (sudoedit /etc/whsp.env), then start the service."
fi
chown root:root /etc/whsp.env
chmod 0600 /etc/whsp.env

install -m 0644 -o root -g root "$here/whsp.service" /etc/systemd/system/whsp.service
systemctl daemon-reload
systemctl enable whsp >/dev/null

if [ "$start" = yes ] || systemctl is-active --quiet whsp; then
    systemctl restart whsp
    sleep 2
    systemctl --no-pager --lines=10 status whsp || true
else
    echo "Installed and enabled, not started. When the env file is filled in: sudo systemctl start whsp"
fi
