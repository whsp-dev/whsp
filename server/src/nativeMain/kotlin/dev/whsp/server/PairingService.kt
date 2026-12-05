package dev.whsp.server

import dev.whsp.core.DeviceMintTokenResponse
import dev.whsp.core.DevicePairApproveRequest
import dev.whsp.core.DevicePairLookupResponse
import dev.whsp.core.DevicePairPollResponse
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.DevicePairStartResponse
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspProtocol
import dev.whsp.server.db.Device_pairing
import io.ktor.http.HttpStatusCode
import kotlin.io.encoding.Base64

/**
 * Browser-to-CLI pairing (`whsp login`). The CLI starts a pairing with its ephemeral public key; the signed-in browser looks
 * it up by user code, mints a CLI session token, seals `{ account_id, email, token, vault_data_key }` to the CLI's key, and
 * approves; the CLI's next poll takes the sealed bundle once and the row is gone. The server only ever holds ciphertext.
 *
 * A pairing that expires with a minted but undelivered token has that session revoked by [reap].
 */
class PairingService(
    private val database: WhspDatabase,
    private val auth: AuthService,
    private val clock: Clock = Clock.System,
    private val ttlMs: Long = PAIRING_TTL_MS,
    private val maxLivePairings: Long = MAX_LIVE_PAIRINGS,
) {
    private val q get() = database.q
    private val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    fun start(req: DevicePairStartRequest): DevicePairStartResponse {
        val key = req.cliPublicKey.trim()
        val raw = key.takeIf { it.startsWith(WhspProtocol.PAIR_PUB_PREFIX) }
            ?.let { runCatching { b64.decode(it.removePrefix(WhspProtocol.PAIR_PUB_PREFIX)) }.getOrNull() }
        if (raw == null || raw.size != 65 || raw[0] != 0x04.toByte()) {
            badRequest("bad_key", "cli_public_key must be ${WhspProtocol.PAIR_PUB_PREFIX}<65-byte P-256 point>")
        }
        val deviceName = req.deviceName.filter { !it.isISOControl() }.trim().take(MAX_DEVICE_NAME).ifEmpty { "whsp-cli" }

        val now = clock.nowMs()
        if (q.countLivePairings(now).executeAsOne() >= maxLivePairings) {
            throw ApiException(HttpStatusCode.ServiceUnavailable, "server_busy", "Too many pairings in progress, try again shortly")
        }
        val id = ServerCrypto.randomId()
        val expires = now + ttlMs
        // A clash on the unique user code is vanishingly rare; try a few before giving up.
        repeat(5) {
            val code = ServerCrypto.userCode()
            val inserted = runCatching { q.insertPairing(id, code, key, deviceName, now, expires) }.isSuccess
            if (inserted) return DevicePairStartResponse(id, code, expires)
        }
        throw ApiException(HttpStatusCode.ServiceUnavailable, "server_busy", "Could not allocate a pairing code, try again")
    }

    /** For the signed-in browser (the route requires a session) to show which device is asking and check its key. */
    fun lookup(userCode: String): DevicePairLookupResponse {
        val p = live(userCode)
        return DevicePairLookupResponse(p.id, p.user_code, p.device_name, p.cli_public_key, p.expires_at_ms, p.status)
    }

    /** Mints the CLI's own session for the signed-in account; only once per pairing. */
    suspend fun mintToken(session: AuthedSession, userCode: String): DeviceMintTokenResponse {
        val p = live(userCode)
        if (p.status != STATUS_PENDING) conflict("pairing_taken", "This pairing was already approved")
        val (token, hash) = auth.createSession(session.accountId, p.device_name)
        val claimed = q.markPairingApproving(session.accountId, hash, p.id).value
        if (claimed == 0L) {
            auth.revokeSession(hash)
            conflict("pairing_taken", "This pairing was already approved")
        }
        return DeviceMintTokenResponse(token, p.cli_public_key, p.id)
    }

    fun approve(session: AuthedSession, req: DevicePairApproveRequest) {
        val bundle = req.sealedBundle.trim()
        val size = runCatching { b64.decode(bundle).size }.getOrNull()
        if (size == null || size < MIN_BUNDLE_BYTES || bundle.length > MAX_BUNDLE_CHARS) badRequest("bad_bundle", "Invalid sealed_bundle")
        val p = live(req.userCode)
        if (p.status == STATUS_PENDING) conflict("pairing_not_minted", "Mint the CLI token for this pairing first")
        if (p.status != STATUS_APPROVING || p.account_id != session.accountId) conflict("pairing_taken", "This pairing was already approved")
        if (q.markPairingApproved(bundle, p.id, session.accountId).value == 0L) conflict("pairing_taken", "This pairing was already approved")
    }

    /** `pending` until approved; then `approved` with the bundle exactly once (the row is deleted). 404 when unknown or expired. */
    fun poll(pairingId: String, userCode: String): DevicePairPollResponse {
        val p = q.livePairingById(pairingId, clock.nowMs()).executeAsOneOrNull()
        if (p == null || p.user_code != WhspAccountCrypto.normalizeUserCode(userCode)) notFound("not_found", "Pairing not found or expired")
        if (p.status != STATUS_APPROVED) return DevicePairPollResponse(STATUS_PENDING)
        database.db.transaction { q.deletePairing(p.id) }
        return DevicePairPollResponse(STATUS_APPROVED, p.sealed_bundle)
    }

    /** Deletes expired pairings and revokes any CLI session that was minted for one but never collected, closing its connections. */
    suspend fun reap() {
        val now = clock.nowMs()
        val revoked = database.db.transactionWithResult {
            q.expiredPairingTokens(now).executeAsList().onEach { q.deleteSession(it) }.also { q.deleteExpiredPairings(now) }
        }
        auth.sockets.revoke(revoked)
    }

    private fun live(userCode: String): Device_pairing = q.livePairingByCode(WhspAccountCrypto.normalizeUserCode(userCode), clock.nowMs()).executeAsOneOrNull()
        ?: notFound("not_found", "Pairing code not found or expired")

    companion object {
        const val STATUS_PENDING = "pending"
        const val STATUS_APPROVING = "approving"
        const val STATUS_APPROVED = "approved"
        const val PAIRING_TTL_MS = 10 * 60_000L
        const val MAX_LIVE_PAIRINGS = 1_000L
        const val MAX_DEVICE_NAME = 64
        const val MAX_BUNDLE_CHARS = 8_192
        const val MIN_BUNDLE_BYTES = 3 + 65 + 28
    }
}
