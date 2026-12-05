# The review account

An app store's reviewers sign in to the mobile app with an account we give them, and they only use the app: they won't send
themselves a notification. `whsp-demo` keeps that account looking used. Every night it puts the account back to its baseline (three
topics and eight example messages), and every hour it sends one message, so a phone signed in to it gets a live notification.

The messages are real: sealed on this machine and stored by the server like anyone's, so the app shows the reviewer exactly what it
shows every user. Nothing in the app or the server knows this account is special.

## Why it can't touch anyone else

- It is the CLI, signed in as the review account, using the public API. The server lets that session change only that account's
  topics and messages.
- Every run first checks, with `whsp whoami --check`, that the session is `WHSP_DEMO_EMAIL`'s and that the server still accepts it;
  anything else stops it before it changes a thing. A `login` approved for another account is signed out again at once.
- Its session lives in `/var/lib/whsp-demo/whsp/`, never in a home folder: the units hide home directories (`ProtectHome=yes`), so
  a run can't pick up anyone's own CLI session.

## What a reset does

1. Removes every topic on the account, the ones a reviewer added included. The server deletes their messages, and each device drops
   them on its next sync.
2. Adds `server`, `backups` and `ci`, each with new keys.
3. Publishes the eight examples, oldest first, kept for 3 days: longer than a day, so one failed run leaves yesterday's in place.

Mutes, deleted messages and changed topics all go back to the baseline. The examples use stand-ins only (`example.com`,
`192.168.1.20`). To change them, edit the `reset` step in `whsp-demo.sh` and push again.

## Setting it up

1. Create the review account in the web app, with a mailbox you control. Keep its password and recovery key in the password
   manager: `whsp-demo` never uses them.
2. From the repo on the Mac, build the CLI and install `whsp-demo` on the server's machine. It runs as the SSH user; no new user.

   ```
   deploy/demo/push.sh user@host arm64
   ```

3. On that machine, set the account's email, sign in, fill the account and start the timers:

   ```
   sudoedit /etc/whsp-demo.env
   whsp-demo login
   whsp-demo reset
   sudo systemctl enable --now whsp-demo-reset.timer whsp-demo-heartbeat.timer
   ```

   `login` prints a link with a code: open it in a browser signed in to the review account (a private window, so your own account
   stays signed in elsewhere), check the code matches and approve it.

4. In the Play Console, App access: the email and password, and a note that new messages arrive every hour.

Running `push.sh` again updates the CLI and the script and keeps the settings, the session and the timers.

## When it fails

`journalctl -u whsp-demo-reset -u whsp-demo-heartbeat` says why. Most likely the server no longer accepts the session: the account
was recovered (which signs out every device) or deleted. Make it usable again (recreate it with the same email if it's gone), run
`whsp-demo login --force`, then `whsp-demo reset`. Before each submission, check that the account still signs in.
