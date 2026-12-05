package dev.whsp.cli

/** The `--help` texts. */
object Help {
    fun of(command: String?): String? = when (command) {
        "keygen" -> KEYGEN
        "pub" -> PUB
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
        whsp: end-to-end encrypted push notifications. The relay only ever sees ciphertext.

        Your devices sign in and hold every topic:
          whsp login                      Sign this device in, approving it in your browser
          whsp topics [add|rm <name>]     List, add or remove your topics
          whsp pub <topic> [message]      Seal and send a notification
          whsp sub [<topic>]              Read notifications, then wait for more
          whsp whoami                     Show who this device is signed in as
          whsp logout                     Sign this device out

        A machine that only sends to one topic, or only reads it, gets that topic's key instead of a sign-in:
          whsp topics key <topic>         Print a topic's publish key (--secret: its secret key) as an env file
          whsp pub --pub <key> [message]  Send with a publish key: it can't read the topic
          whsp sub --sec <key>            Read with a secret key

        Run 'whsp <command> --help' for a command's options.

        Environment:
          WHSP_SERVER    The server for login and keys (default https://whsp.dev); --server overrides it
          WHSP_PUB_KEY   A publish key, for pub without a topic name
          WHSP_SEC_KEY   A secret key, for sub without a topic name

        $EXIT_CODES
    """.trimIndent()

    val KEYGEN = """
        Usage: whsp keygen

        Makes a topic outside any account: its publish key (whsp_pub_...), its secret key (whsp_sec_...) and its topic id, as an
        env file of WHSP_PUB_KEY and WHSP_SEC_KEY ('whsp keygen > alerts.env'). Nothing keeps these keys but that file: no other
        device has them, and nothing recovers them. Prefer 'whsp topics add', which keeps a topic in your vault.
    """.trimIndent()

    val PUB = """
        Usage: whsp pub <topic> [options] [message]
               whsp pub --pub <whsp_pub_...> [options] [message]

        Seals a notification with the topic's publish key and sends the ciphertext to the relay. The topic is one of yours by name
        (see 'whsp topics'), or one topic by its publish key, with no sign-in. With no message argument, the message is read from
        standard input.

        Options:
          --pub <key>           The topic's publish key (or WHSP_PUB_KEY), instead of a name
          --server <url>        With a key: the relay (or WHSP_SERVER; default https://whsp.dev)
          --title <text>        A title
          --priority <p>        1 to 5, or min, low, default, high, max (default 3)
          --tag <tag>           A tag; repeat it, or separate tags with commas
          --click <url>         Where tapping the notification goes
          --action <Label=URL>  A button, up to 3; repeat it for more
          --ttl <time>          How long the relay keeps it for devices that are offline: 1m to 7d, like 30m or 12h (default 24h)

        $KEYS_IN_ENV

        Examples:
          whsp pub alerts --title "Deploy" --tag ci "Release v1.0 is live"
          df -h / | whsp pub alerts --priority high --title "Disk"

        $EXIT_CODES
    """.trimIndent()

    val SUB = """
        Usage: whsp sub [<topic>] [options]
               whsp sub --sec <whsp_sec_...> [options]

        Prints a topic's stored messages, then waits for new ones, opening each with the secret key on this machine. Name one of
        your topics, or none to follow every topic that isn't muted, each message saying which topic it's from; or give one
        topic's secret key, with no sign-in. A dropped connection is retried. Stop it with Ctrl-C.

        Options:
          --sec <key>       The topic's secret key (or WHSP_SEC_KEY), instead of a name
          --server <url>    With a key: the relay (or WHSP_SERVER; default https://whsp.dev)
          --once            Print the stored messages and exit, without waiting for more
          --limit <n>       Exit after n messages in all, across every topic and stored ones included
          --json            One JSON object per message and line, for scripts; a topic by name adds its "topic"
          --delete          Delete each message from the relay once it's shown, for a topic only this machine reads:
                            your other devices won't get it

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
          --name <device>   What your account calls this device (default: this machine's name)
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
               whsp topics add <name>
               whsp topics rm <name> [--yes]

        Your topics, kept in your encrypted vault and synced to your other devices. 'list' (the default) shows each one's name,
        topic id and publish key; 'add' makes a topic and its keys; 'rm' removes one, asking first.

        'key' prints one topic's key as an env file, for a machine that should only send to that topic or only read it, so it
        needs no sign-in (which would open every topic):
          whsp topics key alerts > publisher.env           Its publish key: sends, can't read
          whsp topics key alerts --secret > reader.env     Its secret key: reads every message

        Options:
          --secret  With key: the secret key instead of the publish key
          --yes     With rm: remove without asking

        $EXIT_CODES
    """.trimIndent()
}
