package dev.whsp.cli

import dev.whsp.client.AccountClient
import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.ServerUrl
import dev.whsp.client.Unreachable
import dev.whsp.core.DeviceBundlePayload
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.DevicePairStartResponse
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.http.encodeURLParameter
import platform.posix.system
import kotlin.coroutines.cancellation.CancellationException

/** Opens a page in the person's browser, or does nothing where there is none; it never fails the command. */
fun interface Browser {
    fun open(url: String)
}

/** The command that opens a URL in the person's browser, or null where there's no browser to open. */
internal expect fun browserCommand(): String?

/**
 * The person's browser, through `open` on macOS and `xdg-open` on Linux, run in the background with its output discarded: a launcher
 * that isn't installed, or fails, leaves only the printed URL.
 */
object SystemBrowser : Browser {
    override fun open(url: String) {
        val command = browserCommand() ?: return
        system("$command ${shellQuoted(url)} </dev/null >/dev/null 2>&1 &")
    }
}

/**
 * `whsp login`, `whsp logout` and `whsp whoami` (docs/PROTOCOL.md §5). Login starts a pairing with a fresh key pair, shows the
 * approval page, polls until the signed-in browser approves, opens the sealed bundle here and keeps it in the [SessionFile]. No
 * password is typed in the terminal, and the server only relays ciphertext.
 */
class Login(
    private val account: (ServerUrl) -> AccountClient,
    private val sessionFile: SessionFile,
    private val console: Console,
    private val browser: Browser,
    private val nowMs: () -> Long,
    private val sleep: suspend (Long) -> Unit,
) {
    /** With [replace], a session already here is replaced once the new one works, and its token revoked. */
    suspend fun login(server: ServerUrl, deviceName: String, openBrowser: Boolean, replace: Boolean = false): Int {
        val previous = existingSession(replace)
        val client = account(server)
        val keys = WhspAccountCrypto.generatePairingKeyPair()
        val pairing = client.startPairing(DevicePairStartRequest(keys.publicKey))
        if (!USER_CODE.matches(pairing.userCode)) throw Unreachable(server.http, "the answer isn't a whsp server's (a malformed code)")

        val url = pairingUrl(server.http, pairing.userCode, keys.publicKey, deviceName)
        console.err("To sign in this device, open this page where you're signed in to whsp, and approve it:")
        console.err("")
        console.err("  $url")
        console.err("")
        console.err("Check that the page shows the code ${pairing.userCode}.")
        if (openBrowser) browser.open(url)
        console.err("Waiting for approval…")

        val sealed = waitForApproval(client, server, pairing)
        val session = sessionOf(server, deviceName, openBundle(keys.privateKey, pairing.userCode, sealed))
        // The token must work and the key must open the vault before anything is written; a session that can't is revoked, and so
        // is one whose vault a newer whsp saved: this one couldn't use it.
        val vault = try {
            Vault(client, session, nowMs).read()
        } catch (e: CommandFailure) {
            revokeQuietly(client, session.token)
            throw e
        } catch (e: VaultTooNew) {
            revokeQuietly(client, session.token)
            throw e
        }
        sessionFile.write(session)
        if (previous != null) {
            val revoked = revokeQuietly(account(previous.serverUrl), previous.token)
            val note = if (revoked) "its token is revoked" else "its token couldn't be revoked, so the server may still accept it"
            console.err("whsp: replaced the sign-in as ${previous.email} on ${previous.server}; $note")
        }
        val count = vault.topics.size
        console.out("Signed in as ${session.email} on ${server.http} ($count ${if (count == 1) "topic" else "topics"})")
        return ExitCode.OK
    }

    /** Revokes the token and deletes the session file; the file goes even when the server can't be reached. */
    suspend fun logout(): Int {
        val session = sessionFile.read(strict = false)
        if (session == null) {
            console.err("whsp: not signed in")
            return ExitCode.OK
        }
        val problem = try {
            account(session.serverUrl).logout(session.token)
            null
        } catch (e: Unreachable) {
            e.message
        } catch (e: ServerRefusal) {
            // A token the server no longer knows is already as revoked as it gets.
            if (e.code == ErrorCode.INVALID_TOKEN) null else "${e.message} (${e.code ?: "HTTP ${e.status}"})"
        }
        sessionFile.delete()
        console.out("Signed out of ${session.server}")
        if (problem == null) return ExitCode.OK
        console.err("whsp: this device's token couldn't be revoked: $problem")
        console.err("The session file is deleted, but the server may still accept the token until it is revoked there.")
        return ExitCode.REFUSED
    }

    /** The session's email, server and device; with [check], also asks the server whether it still accepts the token. */
    suspend fun whoami(check: Boolean = false): Int {
        val session = sessionFile.read() ?: throw CommandFailure("not signed in: run 'whsp login'")
        console.out("email   ${session.email}")
        console.out("server  ${session.server}")
        console.out("device  ${printable(session.deviceName)}")
        if (check) {
            // A token the server no longer accepts is refused with invalid_token, which the CLI turns into its own message.
            account(session.serverUrl).me(session.token)
            console.out("status  signed in (the server accepts this device)")
        }
        return ExitCode.OK
    }

    /** The session already here, when [replace] allows replacing it; a file that isn't a session counts as none. */
    private fun existingSession(replace: Boolean): Session? {
        val existing = try {
            sessionFile.read(strict = false)
        } catch (_: CommandFailure) {
            null
        }
        if (existing != null && !replace) {
            throw CommandFailure(
                "already signed in as ${existing.email} on ${existing.server}: run 'whsp logout' first, or 'whsp login --force' to replace it",
            )
        }
        return existing
    }

    /** Polls until the browser approves; the sealed bundle. A dropped connection is retried until the pairing would have expired. */
    private suspend fun waitForApproval(client: AccountClient, server: ServerUrl, pairing: DevicePairStartResponse): String {
        var noted = false
        var sealed: String? = null
        while (sealed == null) {
            sleep(POLL_INTERVAL_MS)
            sealed = try {
                pollOnce(client, server, pairing)
            } catch (e: Unreachable) {
                if (nowMs() > pairing.expiresAtMs) throw e
                if (!noted) console.err("whsp: ${e.message}; still trying")
                noted = true
                null
            }
        }
        return sealed
    }

    /** The sealed bundle once approved, null while it's pending. */
    private suspend fun pollOnce(client: AccountClient, server: ServerUrl, pairing: DevicePairStartResponse): String? {
        val answer = try {
            client.pollPairing(pairing.pairingId, pairing.userCode)
        } catch (e: ServerRefusal) {
            when (e.status) {
                HTTP_NOT_FOUND -> throw CommandFailure("the code ${pairing.userCode} expired before it was approved: run 'whsp login' again")
                HTTP_TOO_MANY_REQUESTS -> return null
                else -> throw e
            }
        }
        if (answer.status != APPROVED) return null
        return answer.sealedBundle ?: throw Unreachable(server.http, "the answer isn't a whsp server's (an approval with no bundle)")
    }

    private suspend fun openBundle(privateKey: String, userCode: String, sealed: String): DeviceBundlePayload = try {
        WhspAccountCrypto.openDeviceBundle(privateKey, userCode, sealed)
    } catch (e: CancellationException) {
        throw e
    } catch (
        // A bundle that doesn't open was sealed to some other key, or tampered with; how the crypto provider or the JSON decoder
        // words it doesn't matter.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        throw CommandFailure("the approval didn't open with this sign-in's key (${e::class.simpleName}): run 'whsp login' again")
    }

    private fun sessionOf(server: ServerUrl, deviceName: String, bundle: DeviceBundlePayload): Session {
        val keyOk = try {
            WhspAccountCrypto.decodeKeyBase64Url(bundle.vaultDataKey)
            true
        } catch (_: IllegalArgumentException) {
            false
        }
        if (!keyOk || !bundle.token.startsWith(WhspProtocol.TOKEN_PREFIX) || bundle.accountId.isBlank()) {
            throw CommandFailure("the approval holds no usable session: run 'whsp login' again")
        }
        return Session(server.http, bundle.accountId, bundle.email, deviceName, bundle.token, bundle.vaultDataKey)
    }

    /** True when the server revoked [token] or no longer knew it; a failure here is only ever reported alongside another outcome. */
    private suspend fun revokeQuietly(client: AccountClient, token: String): Boolean = try {
        client.logout(token)
        true
    } catch (_: Unreachable) {
        false
    } catch (e: ServerRefusal) {
        e.code == ErrorCode.INVALID_TOKEN
    }

    companion object {
        val OPTIONS = setOf("server", "name")
        val FLAGS = setOf("no-browser", "force")

        /** How often to ask whether the browser has approved: the server gives no interval, and the pairing lives ten minutes. */
        const val POLL_INTERVAL_MS = 2_000L
        private const val APPROVED = "approved"
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private val USER_CODE = Regex("[A-Z0-9]{4}-[A-Z0-9]{4}")

        /**
         * The approval page for [userCode] (docs/PROTOCOL.md §5). The key and [deviceName] ride in the fragment, which a browser never
         * sends: the page checks the key against the server's copy and shows the name, which the server never sees. The name is
         * percent-encoded whole, so `&`, `#` and `+` in it stay part of it.
         */
        fun pairingUrl(server: String, userCode: String, cliPublicKey: String, deviceName: String): String =
            "$server/app/pair?code=$userCode#pub=$cliPublicKey&name=${deviceName.encodeURLParameter()}"

        /** `--name`, else this machine's host name, else `whsp-cli`. */
        fun deviceName(args: Args, hostName: String): String {
            val given = args.single("name") ?: return hostName.filter { !it.isISOControl() }.trim().take(MAX_DEVICE_NAME).ifEmpty { "whsp-cli" }
            val name = given.filter { !it.isISOControl() }.trim()
            if (name.isEmpty()) throw UsageException("--name needs a name for this device")
            if (name.length > MAX_DEVICE_NAME) throw UsageException("--name takes at most $MAX_DEVICE_NAME characters")
            return name
        }

        private const val MAX_DEVICE_NAME = 64
    }
}
