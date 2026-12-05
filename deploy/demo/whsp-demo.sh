#!/bin/sh
# Keeps the review account (the one an app store's reviewers sign in to) filled with example notifications. It acts as that account,
# through the CLI and the public API only, like anyone's own backup job: it can't reach any other account. See deploy/demo/DEMO.md.
#
#   whsp-demo login [--force]   Sign this machine in as the review account (once): approve the link in the browser
#   whsp-demo reset             Back to the baseline: remove every topic (and its messages), add the baseline ones, publish examples
#   whsp-demo heartbeat         Publish one message, so a phone following the account gets a live notification
#
# Settings come from /etc/whsp-demo.env (or the file WHSP_DEMO_ENV names), made from whsp-demo.env.example.
set -eu

conf=${WHSP_DEMO_ENV:-/etc/whsp-demo.env}
if [ -r "$conf" ]; then
    set -a
    # The settings file install.sh made, root-owned.
    # shellcheck disable=SC1090
    . "$conf"
    set +a
fi

usage() { echo "usage: whsp-demo login [--force] | reset | heartbeat" >&2; exit 2; }
[ $# -ge 1 ] || usage
mode=$1
shift

email=${WHSP_DEMO_EMAIL:-}
dir=${WHSP_DEMO_DIR:-/var/lib/whsp-demo}
cli=${WHSP_CLI:-/opt/whsp-demo/whsp}
[ -n "$email" ] || { echo "set WHSP_DEMO_EMAIL in $conf to the review account's email" >&2; exit 2; }
case $dir in /*) ;; *) echo "WHSP_DEMO_DIR must be an absolute path" >&2; exit 2 ;; esac
# The folder a person's own session is in would make every command act on their account instead.
[ "${dir%/}" != "${HOME:-/nonexistent}/.config" ] || { echo "WHSP_DEMO_DIR is your own CLI's folder: use one of its own" >&2; exit 2; }
[ -x "$cli" ] || { echo "no whsp binary at $cli (set WHSP_CLI)" >&2; exit 2; }

# The CLI keeps its session in $XDG_CONFIG_HOME/whsp, so this account's session is in $dir/whsp, apart from anyone's own.
export XDG_CONFIG_HOME="$dir"
# A topic key in the environment would win over the session and send to that key's topic instead.
unset WHSP_PUB_KEY WHSP_SEC_KEY
whsp() { "$cli" "$@"; }

lower() { printf '%s' "$1" | tr '[:upper:]' '[:lower:]'; }

# Stops unless this session is the review account's and the server still accepts it. The email is never printed: these lines go to
# the journal.
require_review_account() {
    status=$(whsp whoami --check) || { echo "not signed in as the review account, or the server refused it: run 'whsp-demo login'" >&2; exit 1; }
    signed_in=$(printf '%s\n' "$status" | sed -n 's/^email  *//p')
    [ "$(lower "$signed_in")" = "$(lower "$email")" ] || { echo "this session is another account's, not WHSP_DEMO_EMAIL's: nothing changed" >&2; exit 1; }
}

# One run at a time: a heartbeat landing in the middle of a reset would fail on a topic that's being re-added.
lock() {
    command -v flock >/dev/null 2>&1 || return 0
    exec 9>"$dir/lock"
    flock -w 300 9 || { echo "another whsp-demo run is still going" >&2; exit 1; }
}

publish() {
    whsp pub "$@" >/dev/null
    published=$((published + 1))
}

case $mode in
    login)
        mkdir -p "$dir"
        chmod 700 "$dir"
        whsp login --no-browser --name review-demo "$@"
        # Approved in a browser signed in to another account: sign that one out again rather than keep its session here.
        if ! (require_review_account); then
            whsp logout >/dev/null 2>&1 || true
            echo "that was another account, so it's signed out again: approve the link where the review account is signed in" >&2
            exit 1
        fi
        echo "Signed in as the review account. Next: whsp-demo reset"
        ;;
    reset)
        [ $# -eq 0 ] || usage
        require_review_account
        lock
        # Every topic, the ones a reviewer added included. The topic id is the second column from the end: a name may have spaces
        # (or end in "(muted)"), an id never does.
        listing=$(whsp topics list)
        ids=$(printf '%s\n' "$listing" | awk 'NR > 1 && NF >= 3 { print $(NF - 1) }')
        for id in $ids; do
            whsp topics rm "$id" --yes >/dev/null
        done
        for topic in server backups ci; do
            # Its hint about publish keys is for people: shown only if the add fails.
            out=$(whsp topics add "$topic" 2>&1) || { printf '%s\n' "$out" >&2; exit 1; }
        done
        # Oldest first, so the newest is on top. 3 days outlives the daily reset, so a run that fails leaves yesterday's in place.
        published=0
        publish server --ttl 3d --priority low --tag disk --title "Disk" "Disk usage on / is 41% (182 GB free)"
        publish server --ttl 3d --tag tls --title "Certificate" --click https://example.com "The certificate for example.com renews in 21 days"
        publish backups --ttl 3d --tag backup --title "Nightly backup" "Finished in 4 min 12 s: 2.3 GB, 18,204 files"
        publish backups --ttl 3d --priority high --tag backup,retry --title "Backup target" \
            "The NAS at 192.168.1.20 didn't answer at 02:00; the retry at 02:05 worked"
        publish backups --ttl 3d --tag backup --title "Restore test" "The latest snapshot restored and checked out"
        publish ci --ttl 3d --priority high --tag ci,failed --title "Build #141" "2 tests failed in api on main"
        publish ci --ttl 3d --tag ci,passed --title "Build #142" --action "Open build=https://example.com/builds/142" \
            "All 318 tests passed on main"
        publish ci --ttl 3d --tag deploy --title "Deploy" --click https://example.com/releases "Release v1.4.0 is live"
        echo "Reset to the baseline: removed $(printf '%s\n' "$ids" | grep -c .) topics, added 3, published $published messages"
        ;;
    heartbeat)
        [ $# -eq 0 ] || usage
        require_review_account
        lock
        # Kept for a day; the nightly reset clears it anyway.
        whsp pub server --ttl 1d --priority low --tag heartbeat --title "Heartbeat" "All services responding at $(date -u +%H:%M) UTC" >/dev/null
        echo "Heartbeat published"
        ;;
    *) usage ;;
esac
