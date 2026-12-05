package dev.whsp.server

import dev.whsp.core.AccountMeResponse
import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.DeleteAccountRequest
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.LoginRequest
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.RecoveryChallengeRequest
import dev.whsp.core.RecoveryChallengeResponse
import dev.whsp.core.RecoveryCompleteRequest
import dev.whsp.core.SignupRequest
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspProtocol
import dev.whsp.server.db.Account
import dev.whsp.server.db.Vault
import io.ktor.http.HttpStatusCode
import kotlin.io.encoding.Base64

/** The account a Bearer token belongs to. */
data class AuthedSession(val accountId: String, val email: String, val tokenHash: ByteArray)

/**
 * Zero-knowledge accounts. The server sees `auth_key` / `recovery_auth_key` (stored only as salted hashes) and opaque
 * vault ciphertext; it never sees a password, `vault_data_key`, or anything inside the vault.
 */
class AuthService(
    private val database: WhspDatabase,
    private val allowSignup: Boolean = true,
    private val captcha: CaptchaVerifier? = null,
    private val clock: Clock = Clock.System,
) {
    private val q get() = database.q

    /** The live connections each session opened, closed when it's revoked. */
    val sockets = SessionSockets()
    private val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    suspend fun signup(req: SignupRequest): AuthSessionResponse {
        if (!allowSignup) forbidden("signup_closed", "Sign-up is disabled on this server")
        if (captcha != null && !captcha.verify(req.turnstileToken.orEmpty())) forbidden("captcha_failed", "Human check failed, try again")

        val email = validEmail(req.email)
        val authKey = clientKey(req.authKey, "auth_key")
        val recoveryKey = clientKey(req.recoveryAuthKey, "recovery_auth_key")
        validVault(req.encryptedVault)
        validWrappedKey(req.passwordWrappedKey, "password_wrapped_key")
        validWrappedKey(req.recoveryWrappedKey, "recovery_wrapped_key")

        val now = clock.nowMs()
        val accountId = ServerCrypto.randomId()
        val (authSalt, authHash) = ServerCrypto.verifier(authKey)
        val (recSalt, recHash) = ServerCrypto.verifier(recoveryKey)
        val token = newToken()
        database.db.transaction {
            if (q.accountByEmail(email).executeAsOneOrNull() != null) conflict("email_taken", "An account with this email already exists")
            q.insertAccount(accountId, email, authSalt, authHash, recSalt, recHash, now)
            q.insertVault(accountId, req.encryptedVault, req.passwordWrappedKey, req.recoveryWrappedKey, now)
            q.insertSession(hashToken(token), accountId, WEB_DEVICE, now, now)
        }
        return AuthSessionResponse(accountId, email, token, vaultRecord(accountId))
    }

    fun login(req: LoginRequest): AuthSessionResponse {
        val email = WhspAccountCrypto.normalizeEmail(req.email)
        val authKey = ServerCrypto.decodeKey(req.authKey)
        val account = q.accountByEmail(email).executeAsOneOrNull()
        // Hash even for an unknown email or malformed key, so timing says nothing about which accounts exist.
        val ok = verify(authKey ?: ByteArray(32), account?.auth_salt ?: DUMMY_SALT, account?.auth_hash)
        if (account == null || authKey == null || !ok) unauthorized("invalid_credentials", "Invalid email or password")

        val token = newToken()
        val now = clock.nowMs()
        q.insertSession(hashToken(token), account.id, WEB_DEVICE, now, now)
        return AuthSessionResponse(account.id, account.email, token, vaultRecord(account.id))
    }

    suspend fun logout(session: AuthedSession) {
        revokeSession(session.tokenHash)
    }

    /**
     * Deletes the account of [session] once [DeleteAccountRequest.authKey] proves the password again: [deleteData] removes the
     * account and all it holds, then every session's live connections close. A wrong key is `401 invalid_credentials`, which leaves
     * the session alone.
     */
    suspend fun deleteAccount(session: AuthedSession, req: DeleteAccountRequest, deleteData: suspend (accountId: String) -> Unit) {
        val authKey = ServerCrypto.decodeKey(req.authKey)
        val account = q.accountById(session.accountId).executeAsOneOrNull() ?: noSession()
        val ok = verify(authKey ?: ByteArray(32), account.auth_salt, account.auth_hash)
        if (authKey == null || !ok) unauthorized("invalid_credentials", "Wrong password")
        val sessions = q.sessionTokensForAccount(account.id).executeAsList()
        deleteData(account.id)
        sockets.revoke(sessions)
    }

    fun me(session: AuthedSession): AccountMeResponse {
        val account = q.accountById(session.accountId).executeAsOneOrNull() ?: noSession()
        return AccountMeResponse(account.id, account.email, account.created_at_ms)
    }

    fun getVault(session: AuthedSession): EncryptedVaultRecord = vaultRecord(session.accountId)

    /** Replaces the vault when [PutVaultRequest.expectedRevision] is still current; otherwise 409 and the client re-reads. */
    fun putVault(session: AuthedSession, req: PutVaultRequest): EncryptedVaultRecord {
        validVault(req.encryptedVault)
        req.passwordWrappedKey?.let { validWrappedKey(it, "password_wrapped_key") }
        req.recoveryWrappedKey?.let { validWrappedKey(it, "recovery_wrapped_key") }
        database.db.transaction {
            val current = q.vaultByAccount(session.accountId).executeAsOneOrNull() ?: notFound("not_found", "Vault not found")
            val updated = q.updateVaultIfRevision(
                encrypted_vault = req.encryptedVault,
                password_wrapped_key = req.passwordWrappedKey ?: current.password_wrapped_key,
                recovery_wrapped_key = req.recoveryWrappedKey ?: current.recovery_wrapped_key,
                updated_at_ms = clock.nowMs(),
                account_id = session.accountId,
                revision = req.expectedRevision,
            ).value
            if (updated == 0L) conflict("vault_conflict", "Vault changed elsewhere (revision ${current.revision}); fetch it and retry")
        }
        return vaultRecord(session.accountId)
    }

    fun recoveryChallenge(req: RecoveryChallengeRequest): RecoveryChallengeResponse {
        val account = verifiedRecovery(req.email, req.recoveryAuthKey)
        return RecoveryChallengeResponse(account.id, account.email, vaultRecord(account.id))
    }

    /**
     * Rotates the password verifier, recovery verifier and both wrapped keys in one transaction, revokes every session,
     * and signs the recovering client in with a fresh one.
     */
    suspend fun recoveryComplete(req: RecoveryCompleteRequest): AuthSessionResponse {
        val newAuth = clientKey(req.newAuthKey, "new_auth_key")
        val newRecovery = clientKey(req.newRecoveryAuthKey, "new_recovery_auth_key")
        validVault(req.encryptedVault)
        validWrappedKey(req.newPasswordWrappedKey, "new_password_wrapped_key")
        validWrappedKey(req.newRecoveryWrappedKey, "new_recovery_wrapped_key")

        val account = verifiedRecovery(req.email, req.recoveryAuthKey)
        val (authSalt, authHash) = ServerCrypto.verifier(newAuth)
        val (recSalt, recHash) = ServerCrypto.verifier(newRecovery)
        val token = newToken()
        val now = clock.nowMs()
        val revoked = database.db.transactionWithResult {
            q.updateAccountKeys(authSalt, authHash, recSalt, recHash, account.id)
            val current = q.vaultByAccount(account.id).executeAsOne()
            q.updateVaultIfRevision(
                req.encryptedVault,
                req.newPasswordWrappedKey,
                req.newRecoveryWrappedKey,
                now,
                account.id,
                current.revision,
            )
            val sessions = q.sessionTokensForAccount(account.id).executeAsList()
            q.deleteSessionsForAccount(account.id)
            q.insertSession(hashToken(token), account.id, WEB_DEVICE, now, now)
            sessions
        }
        sockets.revoke(revoked)
        return AuthSessionResponse(account.id, account.email, token, vaultRecord(account.id))
    }

    /** Resolves an `Authorization: Bearer whsp_tok_...` header to its account, or 401. */
    fun authenticate(authorization: String?): AuthedSession {
        val token = authorization?.removePrefix("Bearer ")?.trim()
        if (token.isNullOrEmpty() || !token.startsWith(WhspProtocol.TOKEN_PREFIX)) noSession()
        val hash = hashToken(token)
        val session = q.sessionByHash(hash).executeAsOneOrNull() ?: noSession()
        val account = q.accountById(session.account_id).executeAsOneOrNull() ?: noSession()
        val now = clock.nowMs()
        if (now - session.last_used_at_ms > TOUCH_INTERVAL_MS) q.touchSession(now, hash)
        return AuthedSession(account.id, account.email, hash)
    }

    /**
     * [authenticate] for a live connection, which [sink] carries: from here on, revoking the session closes it. The sink is
     * registered before the token is checked, so a revoke landing between the two still finds it.
     */
    suspend fun authenticateLive(token: String, sink: Sink): AuthedSession {
        sockets.add(hashToken(token), sink)
        return authenticate("Bearer $token")
    }

    /** Creates a session for [accountId] named [deviceName] (used by device pairing); returns the token and its hash. */
    fun createSession(accountId: String, deviceName: String): Pair<String, ByteArray> {
        val token = newToken()
        val hash = hashToken(token)
        val now = clock.nowMs()
        q.insertSession(hash, accountId, deviceName, now, now)
        return token to hash
    }

    /** Ends a session: its token stops working and the connections it opened close. */
    suspend fun revokeSession(tokenHash: ByteArray) {
        q.deleteSession(tokenHash)
        sockets.revoke(listOf(tokenHash))
    }

    private fun noSession(): Nothing = unauthorized("invalid_token", "Missing or invalid session token")

    private fun verifiedRecovery(rawEmail: String, rawKey: String): Account {
        val email = WhspAccountCrypto.normalizeEmail(rawEmail)
        val key = ServerCrypto.decodeKey(rawKey)
        val account = q.accountByEmail(email).executeAsOneOrNull()
        val ok = verify(key ?: ByteArray(32), account?.recovery_salt ?: DUMMY_SALT, account?.recovery_hash)
        if (account == null || key == null || !ok) unauthorized("invalid_recovery_key", "Invalid email or recovery key")
        return account
    }

    private fun verify(key: ByteArray, salt: ByteArray, expected: ByteArray?): Boolean {
        val (_, hash) = ServerCrypto.verifier(key, salt)
        return expected != null && ServerCrypto.constantTimeEquals(hash, expected)
    }

    private fun vaultRecord(accountId: String): EncryptedVaultRecord =
        (q.vaultByAccount(accountId).executeAsOneOrNull() ?: notFound("not_found", "Vault not found")).toRecord()

    private fun Vault.toRecord() = EncryptedVaultRecord(
        revision = revision,
        encryptedVault = encrypted_vault,
        passwordWrappedKey = password_wrapped_key,
        recoveryWrappedKey = recovery_wrapped_key,
        updatedAtMs = updated_at_ms,
    )

    private fun newToken(): String = WhspProtocol.TOKEN_PREFIX + ServerCrypto.randomId(32)

    private fun hashToken(token: String): ByteArray = ServerCrypto.sha256(token.encodeToByteArray())

    private fun validEmail(raw: String): String {
        val email = WhspAccountCrypto.normalizeEmail(raw)
        val at = email.indexOf('@')
        val shaped = at in 1 until email.length - 1 && email.none { it.isWhitespace() }
        if (!shaped || email.length > MAX_EMAIL_CHARS) badRequest("bad_email", "Invalid email address")
        return email
    }

    private fun clientKey(encoded: String, field: String): ByteArray =
        ServerCrypto.decodeKey(encoded) ?: badRequest("bad_key", "$field must be a 32-byte Base64URL key")

    /** AES-256-GCM of the 32-byte vault data key: 12 B IV + 32 B + 16 B tag. */
    private fun validWrappedKey(encoded: String, field: String) {
        val size = runCatching { b64.decode(encoded).size }.getOrNull()
        if (size != WRAPPED_KEY_BYTES) badRequest("bad_key", "$field must be a $WRAPPED_KEY_BYTES-byte Base64URL AES-GCM blob")
    }

    private fun validVault(encoded: String) {
        if (encoded.length > MAX_VAULT_CHARS) throw ApiException(HttpStatusCode.PayloadTooLarge, "payload_too_large", "Vault exceeds 1 MB")
        val size = runCatching { b64.decode(encoded).size }.getOrNull()
        if (size == null || size < MIN_GCM_BYTES) badRequest("bad_vault", "encrypted_vault must be a Base64URL AES-GCM blob")
    }

    companion object {
        const val WEB_DEVICE = "web"
        const val MAX_EMAIL_CHARS = 254
        const val MAX_VAULT_CHARS = 1_048_576
        const val WRAPPED_KEY_BYTES = 60
        const val MIN_GCM_BYTES = 28
        const val TOUCH_INTERVAL_MS = 3_600_000L
        private val DUMMY_SALT = ByteArray(16)
    }
}
