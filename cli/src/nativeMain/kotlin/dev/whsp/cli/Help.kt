package dev.whsp.cli

/** The `--help` texts. */
object Help {
    fun of(command: String?): String? = when (command) {
        "keygen" -> KEYGEN
        "pub" -> PUB
        "sub" -> SUB
        else -> null
    }

    private const val KEYS_IN_ENV = """A key given on the command line stays in your shell history; the variable keeps it out."""

    private const val EXIT_CODES = """Exit codes: 0 done, 1 the server refused or couldn't be reached, 2 a usage error."""

    val MAIN = """
        whsp: end-to-end encrypted push notifications. The relay only ever sees ciphertext.

        Usage:
          whsp keygen                     Make a new topic's keys
          whsp pub --pub <key> [message]  Seal and send a notification
          whsp sub --sec <key>            Read a topic's notifications, then wait for more

        Run 'whsp <command> --help' for a command's options.

        Environment:
          WHSP_SERVER    The relay (default https://whsp.dev); --server overrides it
          WHSP_PUB_KEY   The publish key, for pub
          WHSP_SEC_KEY   The secret key, for sub

        $EXIT_CODES
    """.trimIndent()

    val KEYGEN = """
        Usage: whsp keygen

        Makes a new topic: its publish key (whsp_pub_...), its secret key (whsp_sec_...) and its topic id. Standard output is an env
        file of WHSP_PUB_KEY and WHSP_SEC_KEY, so 'whsp keygen > alerts.env' keeps them.

        Give publishers only the publish key: it can send to the topic but not read it. The secret key reads every message.
    """.trimIndent()

    val PUB = """
        Usage: whsp pub --pub <whsp_pub_...> [options] [message]

        Seals a notification with the topic's publish key and sends the ciphertext to the relay. With no message argument, the
        message is read from standard input.

        Options:
          --pub <key>           The topic's publish key (or WHSP_PUB_KEY)
          --server <url>        The relay (or WHSP_SERVER; default https://whsp.dev)
          --title <text>        A title
          --priority <p>        1 to 5, or min, low, default, high, max (default 3)
          --tag <tag>           A tag; repeat it, or separate tags with commas
          --click <url>         Where tapping the notification goes
          --action <Label=URL>  A button, up to 3; repeat it for more

        $KEYS_IN_ENV

        Examples:
          whsp pub --title "Deploy" --tag ci "Release v1.0 is live"
          df -h / | whsp pub --priority high --title "Disk"

        $EXIT_CODES
    """.trimIndent()

    val SUB = """
        Usage: whsp sub --sec <whsp_sec_...> [options]

        Prints the topic's stored messages, then waits for new ones, opening each with the secret key on this machine. A dropped
        connection is retried. Stop it with Ctrl-C.

        Options:
          --sec <key>       The topic's secret key (or WHSP_SEC_KEY)
          --server <url>    The relay (or WHSP_SERVER; default https://whsp.dev)
          --once            Print the stored messages and exit, without waiting for more
          --limit <n>       Exit after n messages, stored ones included
          --json            One JSON object per message and line, for scripts

        $KEYS_IN_ENV

        $EXIT_CODES
    """.trimIndent()
}
