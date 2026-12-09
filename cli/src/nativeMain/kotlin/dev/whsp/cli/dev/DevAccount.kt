package dev.whsp.cli.dev

import dev.whsp.cli.VERSION
import dev.whsp.client.AccountClient
import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.ServerUrl
import dev.whsp.client.whspHttpClient
import dev.whsp.core.ClientPlatform
import dev.whsp.core.SignupRequest
import dev.whsp.core.TopicVault
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspClient
import kotlinx.coroutines.runBlocking
import kotlin.system.exitProcess
import kotlin.time.Clock

/**
 * `whsp-dev-account <server> <email> <password>`: signs up an account on a development server as the apps do it, keys derived and
 * the vault sealed here, so the server sees only what a sign-up always sends. An account that's there already is left as it is.
 * For scripts/dev-server.sh, never shipped.
 */
fun main(args: Array<String>) {
    if (args.size != USAGE_ARGS) {
        println("usage: whsp-dev-account <server> <email> <password>")
        exitProcess(2)
    }
    val (server, email, password) = args
    runBlocking {
        whspHttpClient(WhspClient(ClientPlatform.CLI, VERSION)).use { http ->
            try {
                AccountClient(http, ServerUrl.parse(server)).signUp(signUpRequest(email, password))
                println("dev account: created $email")
            } catch (e: ServerRefusal) {
                if (e.code != ErrorCode.EMAIL_TAKEN) throw e
                println("dev account: $email is there already")
            }
        }
    }
}

private const val USAGE_ARGS = 3

private suspend fun signUpRequest(email: String, password: String): SignupRequest {
    val normalized = WhspAccountCrypto.normalizeEmail(email)
    val master = WhspAccountCrypto.deriveMasterKeys(normalized, password)
    val recovery = WhspAccountCrypto.deriveRecoveryKeys(WhspAccountCrypto.generateRecoveryKey())
    val vaultDataKey = WhspAccountCrypto.generateVaultDataKey()
    return SignupRequest(
        email = normalized,
        authKey = master.authKey,
        recoveryAuthKey = recovery.recoveryAuthKey,
        encryptedVault = WhspAccountCrypto.encryptVault(vaultDataKey, TopicVault(updatedAtMs = Clock.System.now().toEpochMilliseconds())),
        passwordWrappedKey = WhspAccountCrypto.wrapVaultDataKey(master.passwordUnlockKey, vaultDataKey, "password"),
        recoveryWrappedKey = WhspAccountCrypto.wrapVaultDataKey(recovery.recoveryUnlockKey, vaultDataKey, "recovery"),
    )
}
