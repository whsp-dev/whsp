package dev.whsp.server

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.io.encoding.Base64

/**
 * The live connections each session opened, by its token's hash, so revoking a session closes them: a client signed out (logout,
 * recovery, an expired pairing) stops receiving ciphertext at once, not whenever its connection happens to drop. Each such
 * connection closes with `1008 invalid_token` (docs/PROTOCOL.md §3).
 */
class SessionSockets {
    private val mutex = Mutex()
    private val byToken = HashMap<String, MutableSet<Sink>>()

    /** [sink]'s connection was opened with the session [tokenHash] names. */
    suspend fun add(tokenHash: ByteArray, sink: Sink) {
        mutex.withLock { byToken.getOrPut(key(tokenHash)) { LinkedHashSet() }.add(sink) }
    }

    /** [sink]'s connection ended. */
    suspend fun remove(sink: Sink) {
        mutex.withLock {
            byToken.values.forEach { it.remove(sink) }
            byToken.entries.removeAll { it.value.isEmpty() }
        }
    }

    /** These sessions are revoked: their connections close. */
    suspend fun revoke(tokenHashes: Collection<ByteArray>) {
        mutex.withLock { tokenHashes.forEach { hash -> byToken.remove(key(hash))?.forEach { it.revoke() } } }
    }

    private fun key(tokenHash: ByteArray) = Base64.encode(tokenHash)
}
