package dev.whsp.cli

import dev.whsp.core.WhspCrypto

/**
 * `whsp keygen`: makes a new topic's keys. Standard output is an env file (`whsp keygen > alerts.env`) of the variables `pub` and `sub`
 * read, in the plain `NAME=value` form a shell (`set -a; . ./alerts.env`), systemd and Docker all take; the note on which key goes
 * where is on standard error.
 */
class Keygen(private val console: Console) {
    suspend fun run(): Int {
        val keys = WhspCrypto.generateTopicKeyPair()
        console.out("# whsp topic ${keys.topicId}")
        console.out("$ENV_PUB_KEY=${keys.publicKey}")
        console.out("$ENV_SEC_KEY=${keys.privateKey}")
        console.err("Publishers need only $ENV_PUB_KEY: it can send to the topic but not read it.")
        console.err("Keep $ENV_SEC_KEY secret: it reads every message on the topic.")
        return ExitCode.OK
    }
}
