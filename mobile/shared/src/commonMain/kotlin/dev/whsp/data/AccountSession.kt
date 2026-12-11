package dev.whsp.data

import dev.whsp.client.AccountClient
import dev.whsp.client.ErrorCode
import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.VaultChange
import dev.whsp.client.VaultSnapshot
import dev.whsp.client.WhspLog
import dev.whsp.client.editVault
import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.LoginRequest
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.SignupRequest
import dev.whsp.core.TopicVault
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.time.Clock

/**
 * What an unlocked account holds in memory: the token, `vault_data_key`, and the vault as read at [revision], every field kept
 * (what edits change and saves write back, docs/PROTOCOL.md §4).
 */
internal class OpenAccount(
    val accountId: String,
    val email: String,
    val token: String,
    val vaultDataKey: ByteArray,
    var revision: Long,
    var vaultJson: JsonObject,
    var vaultRecord: EncryptedVaultRecord,
)

private val recordJson = Json { ignoreUnknownKeys = true }

private val log = WhspLog.logger(LogTag.SESSION)

/**
 * [Session] on the server through [api], with the session sealed in [store] so the app opens without the password (decision 4),
 * and the email in [preferences] for the lock screen. [forgetCache] deletes what the phone keeps for the account beyond that (the
 * ciphertext cache): signing out. [iterations] is PBKDF2's rounds; only a test changes it.
 */
class AccountSession(
    private val api: AccountClient,
    private val store: SecretStore,
    private val preferences: Preferences,
    private val scope: CoroutineScope,
    private val forgetCache: suspend () -> Unit = {},
    private val clock: Clock = Clock.System,
    private val iterations: Int = WhspProtocol.PBKDF2_ITERATIONS,
) : Session {
    private val mutableState = MutableStateFlow<SessionState>(SessionState.Starting)
    override val state: StateFlow<SessionState> = mutableState.asStateFlow()

    private val lock = Mutex()
    private var open: OpenAccount? = null

    init {
        scope.launch { restore() }
    }

    /** The open account, for the repositories that act for it (sync, topics); null unless unlocked. */
    internal val account: OpenAccount? get() = open

    /** Reads the sealed session, if any: unlocked at once from it, then the vault is refreshed from the server. */
    private suspend fun restore() {
        val record = store.read()?.let { bytes ->
            try {
                recordJson.decodeFromString(SessionRecord.serializer(), bytes.decodeToString())
            } catch (e: IllegalArgumentException) {
                // Its message quotes the record, keys and all: the class alone, and redacted() drops the message anyway.
                log.w { "the sealed session doesn't read (${e::class.simpleName}): signing in again" }
                null
            }
        }
        val opened = record?.let { reopen(it) }
        if (opened == null) {
            store.clear()
            mutableState.value = preferences.email?.let { SessionState.Locked(it) } ?: SessionState.SignedOut()
            return
        }
        refreshVault()
    }

    private suspend fun reopen(record: SessionRecord): OpenAccount? = try {
        val key = WhspAccountCrypto.decodeKeyBase64Url(record.vaultDataKey)
        val json = WhspAccountCrypto.decryptVaultJson(key, record.vault.encryptedVault)
        val account = OpenAccount(record.accountId, record.email, record.token, key, record.vault.revision, json, record.vault)
        lock.withLock { publish(account, null) }
        account
    } catch (
        // A record that no longer opens (a key or vault written wrong) is dropped, and the person signs in again.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        if (e is CancellationException) throw e
        log.w(e) { "the sealed session doesn't open: signing in again" }
        null
    }

    /**
     * Fetches the vault again; a revoked token locks the app. Without a connection, or with a vault this app can't open (a newer
     * one, or one written wrong), the sealed copy stays: it runs unattended (at launch, on a push), so it never throws.
     */
    override suspend fun refreshVault() {
        fetchVault()
    }

    /**
     * [refreshVault], saying whether the server answered for the account still open: only then does the vault held say what the
     * server's does (taken, or newer already, a save having landed meanwhile). What a topic's leaving is checked against.
     */
    suspend fun fetchVault(): Boolean {
        val account = open ?: return false
        try {
            adopt(account, api.vault(account.token))
            return open === account
        } catch (e: ServerRefusal) {
            log.i(e) { "refreshing the vault was refused" }
            refused(e)
            return false
        } catch (e: Unreachable) {
            // Offline: the topics as last sealed stay.
            log.i(e) { "refreshing the vault: no connection, the sealed copy stays" }
            return false
        } catch (
            // A vault that won't open here (NewerVaultException, a broken one) or one that won't seal: what's sealed stays.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            if (e is CancellationException) throw e
            log.e(e) { "refreshing the vault failed: the sealed copy stays" }
            return false
        }
    }

    /**
     * Makes the change [change] returns to the vault and saves it (docs/PROTOCOL.md §4): applied to the JSON held here, every field
     * kept, sealed under `vault_data_key`, and written with `expected_revision`. When another device wrote first, the vault is
     * fetched again and [change] asked again ([editVault]); it returns null when there's nothing left to change. Once saved, the
     * vault held here and [state] are the new one, so the inbox and the push registration follow at once. The change made, or null.
     */
    suspend fun editVault(change: (VaultSnapshot) -> VaultChange?): VaultChange? {
        val account = checkNotNull(open)
        var fetch = false
        return try {
            editVault(
                read = {
                    // The vault held here first; after a conflict, the one another device saved.
                    if (fetch) adopt(account, api.vault(account.token))
                    fetch = true
                    lock.withLock { VaultSnapshot(account.revision, account.vaultJson) }
                },
                write = { current, changed ->
                    val encrypted = WhspAccountCrypto.encryptVaultJson(account.vaultDataKey, changed)
                    val record = api.putVault(account.token, PutVaultRequest(expectedRevision = current.revision, encryptedVault = encrypted))
                    lock.withLock {
                        if (open !== account) return@withLock
                        account.revision = record.revision
                        account.vaultJson = changed
                        account.vaultRecord = record
                        seal(account)
                        publish(account, (mutableState.value as? SessionState.Unlocked)?.recoveryKey)
                    }
                },
                nowMs = { clock.now().toEpochMilliseconds() },
                change = change,
            )
        } catch (refusal: ServerRefusal) {
            refused(refusal)
            throw refusal
        }
    }

    /**
     * The vault held here, at the revision it was read at: what a webhook token sent to the server is checked against (`vault_revision`).
     * With [fresh], fetched from the server first, after it answered `409 vault_conflict`; that fetch throws as the server does.
     */
    internal suspend fun vaultSnapshot(fresh: Boolean): VaultSnapshot {
        val account = checkNotNull(open)
        if (fresh) adopt(account, api.vault(account.token))
        return lock.withLock { VaultSnapshot(account.revision, account.vaultJson) }
    }

    /**
     * Takes [record], fetched for [account], as the vault held here, unless the account closed meanwhile or a save landed after it was
     * read: a fetch answered during a save would otherwise put the vault from before that save back.
     */
    private suspend fun adopt(account: OpenAccount, record: EncryptedVaultRecord) {
        val json = WhspAccountCrypto.decryptVaultJson(account.vaultDataKey, record.encryptedVault)
        lock.withLock {
            if (open !== account || record.revision < account.revision) return
            account.revision = record.revision
            account.vaultJson = json
            account.vaultRecord = record
            seal(account)
            publish(account, (mutableState.value as? SessionState.Unlocked)?.recoveryKey)
        }
    }

    override suspend fun config(): ServerPublicConfig = api.config()

    override suspend fun signUp(email: String, password: String, captchaToken: String?, onStep: (SignInStep) -> Unit) {
        onStep(SignInStep.DerivingKeys)
        val prepared = withContext(Dispatchers.Default) {
            val master = WhspAccountCrypto.deriveMasterKeys(email, password, iterations)
            val recoveryKey = WhspAccountCrypto.generateRecoveryKey()
            val recovery = WhspAccountCrypto.deriveRecoveryKeys(recoveryKey)
            val vaultDataKey = WhspAccountCrypto.generateVaultDataKey()
            val vault = emptyVault()
            val request = SignupRequest(
                email = WhspAccountCrypto.normalizeEmail(email),
                authKey = master.authKey,
                recoveryAuthKey = recovery.recoveryAuthKey,
                encryptedVault = WhspAccountCrypto.encryptVaultJson(vaultDataKey, vault),
                passwordWrappedKey = WhspAccountCrypto.wrapVaultDataKey(master.passwordUnlockKey, vaultDataKey, PASSWORD),
                recoveryWrappedKey = WhspAccountCrypto.wrapVaultDataKey(recovery.recoveryUnlockKey, vaultDataKey, RECOVERY),
                turnstileToken = captchaToken,
            )
            Triple(request, vaultDataKey, recoveryKey)
        }
        onStep(SignInStep.Checking)
        val (request, vaultDataKey, recoveryKey) = prepared
        val response = api.signUp(request)
        onStep(SignInStep.Opening)
        openAccount(response, vaultDataKey, WhspAccountCrypto.decryptVaultJson(vaultDataKey, response.vault.encryptedVault), recoveryKey)
    }

    override fun recoveryKeySaved() {
        val current = mutableState.value as? SessionState.Unlocked ?: return
        mutableState.value = current.copy(recoveryKey = null)
    }

    override suspend fun signIn(email: String, password: String, onStep: (SignInStep) -> Unit) {
        onStep(SignInStep.DerivingKeys)
        val master = withContext(Dispatchers.Default) { WhspAccountCrypto.deriveMasterKeys(email, password, iterations) }
        onStep(SignInStep.Checking)
        val response = api.logIn(LoginRequest(WhspAccountCrypto.normalizeEmail(email), master.authKey))
        onStep(SignInStep.Opening)
        val (vaultDataKey, json) = try {
            withContext(Dispatchers.Default) {
                val key = WhspAccountCrypto.unwrapVaultDataKey(master.passwordUnlockKey, response.vault.passwordWrappedKey, PASSWORD)
                key to WhspAccountCrypto.decryptVaultJson(key, response.vault.encryptedVault)
            }
        } catch (
            // Signed in, but the vault won't open (it was written wrong): don't leave a live token behind.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            if (e is CancellationException) throw e
            log.w(e) { "signed in, but the vault doesn't open: signing out again" }
            revoke(response.token)
            throw VaultUnreadable(e)
        }
        openAccount(response, vaultDataKey, json, null)
    }

    override suspend fun lock() {
        val token = close { email -> SessionState.Locked(email) }
        token?.let { revoke(it) }
    }

    override suspend fun signOut() {
        val token = close { SessionState.SignedOut() }
        preferences.email = null
        forget()
        token?.let { revoke(it) }
    }

    override suspend fun deleteAccount(password: String) {
        val account = checkNotNull(open)
        val master = withContext(Dispatchers.Default) { WhspAccountCrypto.deriveMasterKeys(account.email, password, iterations) }
        try {
            api.deleteAccount(account.token, master.authKey)
        } catch (refusal: ServerRefusal) {
            refused(refusal)
            throw refusal
        }
        close { SessionState.SignedOut(deleted = true) }
        preferences.email = null
        forget()
    }

    override suspend fun forgetEmail() {
        preferences.email = null
        forget()
        lock.withLock { if (mutableState.value is SessionState.Locked) mutableState.value = SessionState.SignedOut() }
    }

    /** The server refused the token (on a request or the live connection): lock, saying the session ended. */
    internal suspend fun refused(refusal: ServerRefusal) {
        if (refusal.code != ErrorCode.INVALID_TOKEN) return
        log.w { "the server no longer accepts the session: locking" }
        close { email -> SessionState.Locked(email, expired = true) }
    }

    private suspend fun openAccount(response: AuthSessionResponse, vaultDataKey: ByteArray, json: JsonObject, recoveryKey: String?) {
        val account = OpenAccount(
            response.accountId,
            response.email,
            response.token,
            vaultDataKey,
            response.vault.revision,
            json,
            response.vault,
        )
        lock.withLock {
            open?.vaultDataKey?.fill(0)
            open = account
            seal(account)
            preferences.email = response.email
            publish(account, recoveryKey)
        }
    }

    /** Shows [account] as unlocked; the caller holds [lock]. */
    private fun publish(account: OpenAccount, recoveryKey: String?) {
        open = account
        val vault = recordJson.decodeFromJsonElement(TopicVault.serializer(), account.vaultJson)
        mutableState.value = SessionState.Unlocked(account.accountId, account.email, vault, recoveryKey)
    }

    private suspend fun seal(account: OpenAccount) {
        val record = SessionRecord(
            account.accountId,
            account.email,
            account.token,
            WhspAccountCrypto.encodeKeyBase64Url(account.vaultDataKey),
            account.vaultRecord,
        )
        store.write(recordJson.encodeToString(SessionRecord.serializer(), record).encodeToByteArray())
    }

    /** Forgets the keys here and in the keystore; the new state comes from [next] with the account's email. The token, to revoke. */
    private suspend fun close(next: (String) -> SessionState): String? = lock.withLock {
        val account = open
        val email = account?.email ?: (mutableState.value as? SessionState.Locked)?.email ?: preferences.email
        open = null
        account?.vaultDataKey?.fill(0)
        store.clear()
        mutableState.value = email?.let(next) ?: SessionState.SignedOut()
        account?.token
    }

    private suspend fun forget() {
        try {
            forgetCache()
        } catch (
            // The cache holds only ciphertext; one that can't be deleted now is deleted with the app's data.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            if (e is CancellationException) throw e
            log.w(e) { "the message cache couldn't be deleted" }
        }
    }

    /** Revokes [token] on the server; one that can't be reached keeps a session nobody can use. */
    private suspend fun revoke(token: String) {
        try {
            api.logout(token)
        } catch (e: ServerRefusal) {
            // Already gone.
            log.d { "revoking the session: already gone (${e.code ?: e.status})" }
        } catch (e: Unreachable) {
            // The token left this phone, the only place that had it.
            log.i(e) { "revoking the session: no connection, the token is forgotten here" }
        }
    }

    private fun emptyVault(): JsonObject = buildJsonObject {
        put(VERSION, WhspProtocol.VAULT_VERSION)
        put(UPDATED_AT, clock.now().toEpochMilliseconds())
        putJsonArray(TOPICS) {}
    }

    private companion object {
        const val PASSWORD = "password"
        const val RECOVERY = "recovery"
        const val VERSION = "version"
        const val UPDATED_AT = "updated_at_ms"
        const val TOPICS = "topics"
    }
}
