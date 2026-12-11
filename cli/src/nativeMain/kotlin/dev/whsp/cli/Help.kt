package dev.whsp.cli

/** The `--help` texts. */
object Help {
    fun of(command: String?): String? = when (command) {
        "pub" -> PUB
        "bridge" -> BRIDGE
        "sub" -> SUB
        "login" -> LOGIN
        "logout" -> LOGOUT
        "whoami" -> WHOAMI
        "topics" -> TOPICS
        else -> null
    }

    private const val KEYS_IN_ENV = """A key given on the command line stays in your shell history; the variable keeps it out."""

    private const val EXIT_CODES = """Exit codes: 0 done, 1 refused (by the server, or not signed in) or unreachable, 2 a usage error."""

    val MAIN = """
        whsp: end-to-end encrypted push notifications. The server only ever sees ciphertext, except a webhook topic's messages,
        which it seals as they arrive ('whsp topics --help').

        Every topic belongs to your account, and there are two ways to use one.

        Your own devices sign in. A signed-in device holds the keys to all your topics and finds them by name:
          whsp login                    Sign this device in, approving it in your browser
          whsp topics                   List your topics ('topics add <name>' makes one, 'topics rm <name>' removes one,
                                        'topics mute <name>' leaves one out of 'whsp sub', 'topics unmute <name>' brings it back)
          whsp pub <topic> [message]    Send a notification
          whsp sub [<topic>]            Read notifications, then wait for more; with no topic, from all of them
          whsp whoami                   Show who this device is signed in as ('whsp logout' signs it out)

        A machine that only sends to one topic (a cron job, CI, a server) or only reads one doesn't sign in: it gets that topic's
        key. It can't see your other topics or change your account.
          whsp topics key <topic>             On your device: print the topic's publish key, which sends but can't read
          whsp topics key <topic> --secret    On your device: print its secret key, which reads
          whsp pub [message]                  On the machine, with WHSP_PUB_KEY set from what 'topics key' printed
          whsp sub                            On the machine, with WHSP_SEC_KEY set likewise

        An app that can't run whsp but can send to ntfy or call a URL (Home Assistant, Uptime Kuma, Grafana) sends to a bridge,
        which seals for it:
          whsp bridge                         Take ntfy-style notifications on a local port and seal them here

        Run 'whsp <command> --help' for a command's options, and 'whsp --version' for the version.

        Environment:
          WHSP_SERVER    The server to sign in to, and the one a key is used on (default https://whsp.dev); --server overrides it
          WHSP_PUB_KEY   A topic's publish key: pub sends to that topic, with no sign-in
          WHSP_SEC_KEY   A topic's secret key: sub reads that topic, with no sign-in
          WHSP_LOG       Log what the client does to standard error, for finding out why a command failed: debug, info, warn or error

        $EXIT_CODES
    """.trimIndent()

    val PUB = """
        Usage: whsp pub <topic> [options] [message]           On a signed-in device: a topic of yours by name
               whsp pub [options] [message]                   With WHSP_PUB_KEY set (or --pub <key>): that key's topic

        Seals a notification with the topic's publish key on this machine and sends only the ciphertext to the server. With no
        message argument, the message is read from standard input. A key comes from 'whsp topics key <topic>' on a signed-in
        device; with one, this machine needs no sign-in.

        Options:
          --pub <key>           The topic's publish key (or WHSP_PUB_KEY), instead of a name
          --server <url>        With a key: the relay (or WHSP_SERVER; default https://whsp.dev)
          --title <text>        A title
          --priority <p>        1 to 5, or min, low, default, high, max (default 3)
          --tag <tag>           A tag; repeat it, or separate tags with commas
          --click <url>         Where tapping the notification goes
          --action <Label=URL>  A button, up to 3; repeat it for more
          --ttl <time>          How long the relay keeps it: 1h, 12h, 1d, 3d or 7d, or other hours or days (default 3d;
                                whsp.dev keeps 7d at most)

        $KEYS_IN_ENV

        Examples:
          whsp pub alerts --title "Deploy" --tag ci "Release v1.0 is live"
          df -h / | whsp pub alerts --priority high --title "Disk"

        $EXIT_CODES
    """.trimIndent()

    val BRIDGE = """
        Usage: whsp bridge [--listen <host:port>] [--server <url>]

        Takes notifications the way ntfy does and seals each one here with the publish key in its request, so an app with an ntfy
        setting, or anything that can call a URL, sends to whsp without the server ever seeing the message. It needs no sign-in
        and holds no secret key: send to it with a topic's publish key, from 'whsp topics key <topic>', where ntfy has a topic.

          POST or PUT /<publish key>              The body is the message
          GET /<publish key>/publish?message=…    Also /send and /trigger, for apps that can only GET
          POST or PUT / with JSON                 {"topic": "<publish key>", "message": …}

        Headers, or the same as query parameters: X-Title, X-Priority (1 to 5, or min, low, default, high, max, urgent), X-Tags,
        X-Click, X-Actions (view actions; others are left out) and X-TTL (12h, 3d, or seconds). What whsp can't show, like
        attachments, is left out and the message still arrives. docs/BRIDGE.md has the details.

        What reaches the bridge is plain text until it's sealed, so it listens only on this machine unless --listen says
        otherwise. Keep it on a network you trust; for services on the internet, run your own Cloudflare Worker instead.

        Options:
          --listen <host:port>  Where to listen (default 127.0.0.1:8090; 0.0.0.0:8090 for the whole network)
          --server <url>        The relay to send to (or WHSP_SERVER; default https://whsp.dev)

        Examples:
          whsp bridge --listen 0.0.0.0:8090
          curl -H "X-Title: Laundry" -d "Washing machine done" http://192.168.1.20:8090/whsp_pub_…

        It runs until stopped, answering each request with the relay's message id or a refusal: {"error": …, "message": …}.
    """.trimIndent()

    val SUB = """
        Usage: whsp sub [<topic>] [options]    On a signed-in device: a topic of yours by name, or every one that isn't muted
               whsp sub [options]              With WHSP_SEC_KEY set (or --sec <key>): that key's topic

        Prints a topic's stored messages, then waits for new ones, opening each with the secret key on this machine. Following
        several topics, each message says which it's from. A key comes from 'whsp topics key <topic> --secret' on a signed-in
        device; with one, this machine needs no sign-in. A dropped connection is retried. Stop it with Ctrl-C.

        Options:
          --sec <key>       The topic's secret key (or WHSP_SEC_KEY), instead of a name
          --server <url>    With a key: the relay (or WHSP_SERVER; default https://whsp.dev)
          --once            Print the stored messages and exit, without waiting for more
          --limit <n>       Exit after n messages in all, across every topic and stored ones included
          --json            One JSON object per message and line, for scripts; a topic by name adds its "topic"
          --delete          Signed in: delete each message from the server once it's shown, for a topic only this machine
                            reads (your other devices won't get it)

        $KEYS_IN_ENV

        $EXIT_CODES
    """.trimIndent()

    val LOGIN = """
        Usage: whsp login [--server <url>] [--name <device>] [--no-browser] [--force]

        Signs this device in to your account without typing your password here. It prints a page to open where you're signed in
        to whsp (and tries to open it): check the code it shows, approve, and this device gets its own session and your topics'
        keys, sealed to a key made for this sign-in. The server never sees them.

        Options:
          --server <url>    The server (or WHSP_SERVER; default https://whsp.dev)
          --name <device>   What the approval page and whoami call this device (default: this machine's name)
          --no-browser      Only print the page, for a machine without a browser
          --force           Replace this device's sign-in, revoking its token once the new one works

        The session is kept in ${'$'}XDG_CONFIG_HOME/whsp/session.json, else ~/.config/whsp/session.json, readable only by you:
        it holds the key to your vault.

        $EXIT_CODES
    """.trimIndent()

    val LOGOUT = """
        Usage: whsp logout

        Revokes this device's session on the server and deletes the session file. The file is deleted even when the server can't
        be reached; then the exit code is 1, and the session stays valid on the server until it is revoked there.
    """.trimIndent()

    val WHOAMI = """
        Usage: whsp whoami [--check]

        Shows the email, server and device name this device is signed in with, from the session file. It never shows the session's
        token or keys.

        Options:
          --check   Also ask the server whether it still accepts this device's sign-in

        $EXIT_CODES
    """.trimIndent()

    val TOPICS = """
        Usage: whsp topics [list]
               whsp topics key <name> [--secret]
               whsp topics add <name> [--webhook]
               whsp topics url <name> [--rotate]
               whsp topics rm <name> [--yes]
               whsp topics mute <name>
               whsp topics unmute <name>

        Your topics, kept in your encrypted vault and synced to your other devices. 'list' (the default) shows each one's name,
        kind, topic id and publish key. 'add' makes a topic: its keys on this device, and its id registered to your account so the
        server carries it. 'rm' removes one, asking first: the server forgets it and deletes its stored messages, and its keys stop
        working everywhere.

        A topic receives messages one of two ways, picked when it's made and fixed for its life. Sealed (the default): send with
        'whsp pub', a script or the bridge, and each message is sealed before it leaves, so only your devices can read it. Webhook
        ('add <name> --webhook'): anything that can call a URL (Home Assistant, Uptime Kuma) posts JSON or text to the topic's
        private URL, and the server seals each message as it arrives. 'add' prints that URL and 'url' prints it again; 'url
        --rotate' makes a new one, and the old one stops at once. Whoever holds the URL can send to the topic.

        'mute' leaves a topic out of 'whsp sub' with no topic, on every device; 'unmute' brings it back. Its messages still arrive
        and 'whsp sub <name>' still reads them. Muting is kept in your vault, so the server never knows.

        'key' prints one topic's key as an env file, for a machine that should only send to that topic or only read it. That
        machine needs no sign-in, which would give it every topic:
          whsp topics key alerts > publisher.env           Its publish key: sends, can't read
          whsp topics key alerts --secret > reader.env     Its secret key: reads every message
        Use the file as a systemd EnvironmentFile, a Docker --env-file or a CI secret, or in a shell: set -a; . ./publisher.env

        Options:
          --secret   With key: the secret key instead of the publish key
          --webhook  With add: a webhook topic, posted to at a URL and sealed by the server
          --rotate   With url: a new URL, stopping the old one
          --yes      With rm: remove without asking

        $EXIT_CODES
    """.trimIndent()
}
