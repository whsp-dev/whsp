#!/bin/sh
# Installs (or updates) whsp-demo and its two timers on this machine. Run with sudo, from the folder this script is in:
#
#   sudo sh ./install.sh <whsp CLI binary> [user to run as, default: you]
#
# Runs as an existing user (no new one): the review account's session goes in /var/lib/whsp-demo, owned by that user, apart from
# their own CLI's. Safe to run again: it keeps /etc/whsp-demo.env and the session, and leaves the timers as they were.
set -eu

[ "$(id -u)" -eq 0 ] || { echo "run this with sudo" >&2; exit 1; }
[ $# -ge 1 ] || { echo "usage: sudo sh ./install.sh <whsp binary> [user]" >&2; exit 1; }
binary=$1
user=${2:-${SUDO_USER:-}}
here=$(cd "$(dirname "$0")" && pwd)
[ -f "$binary" ] || { echo "no such binary: $binary" >&2; exit 1; }
[ -n "$user" ] && [ "$user" != root ] || { echo "name the user to run as (not root)" >&2; exit 1; }
id "$user" >/dev/null 2>&1 || { echo "no such user: $user" >&2; exit 1; }
group=$(id -gn "$user")

install -d -m 0755 -o root -g root /opt/whsp-demo
install -m 0755 -o root -g root "$binary" /opt/whsp-demo/whsp
install -m 0755 -o root -g root "$here/whsp-demo.sh" /usr/local/bin/whsp-demo
install -d -m 0700 -o "$user" -g "$group" /var/lib/whsp-demo

# The settings: made once from the template, then left alone. Readable by the user it runs as, changed only by root.
if [ ! -e /etc/whsp-demo.env ]; then
    install -m 0640 -o root -g "$group" "$here/whsp-demo.env.example" /etc/whsp-demo.env
    echo "Made /etc/whsp-demo.env from the template: set WHSP_DEMO_EMAIL (sudoedit /etc/whsp-demo.env)."
fi

for unit in whsp-demo-reset whsp-demo-heartbeat; do
    sed "s/@USER@/$user/" "$here/$unit.service" > "/etc/systemd/system/$unit.service"
    chmod 0644 "/etc/systemd/system/$unit.service"
    install -m 0644 -o root -g root "$here/$unit.timer" "/etc/systemd/system/$unit.timer"
done
systemctl daemon-reload

if systemctl is-enabled --quiet whsp-demo-reset.timer; then
    echo "Updated whsp-demo; the timers run as before."
else
    echo "Installed, timers not started. Next, as $user: whsp-demo login, then whsp-demo reset;"
    echo "then: sudo systemctl enable --now whsp-demo-reset.timer whsp-demo-heartbeat.timer"
fi
