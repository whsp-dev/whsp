package dev.whsp.data

/**
 * The Keychain's twin of [KeystoreSecretStore]. iOS is declared, not developed (docs/MOBILE.md, decision 7): the store is named here
 * so the graph is the same on both platforms, and is written with the iOS app.
 */
class KeychainSecretStore : SecretStore {
    override suspend fun read(): ByteArray? = TODO()

    override suspend fun write(secret: ByteArray): Unit = TODO()

    override suspend fun clear(): Unit = TODO()
}
