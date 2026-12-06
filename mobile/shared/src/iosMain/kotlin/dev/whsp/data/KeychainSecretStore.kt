package dev.whsp.data

import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import dev.whsp.push.KeychainException
import dev.whsp.push.KeychainItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSUserDefaults

/**
 * The Keychain's twin of [KeystoreSecretStore] (docs/IOS.md §2.2): one generic-password item holding the record whole
 * ([KeychainItem], which the Notification Service Extension reads the same way: mobile/push). The item is in the access group the
 * app shares with its extension, so a push is opened with the vault kept here, while the phone is locked too.
 */
class KeychainSecretStore(service: String = KeychainItem.SESSION) : SecretStore {
    private val item = KeychainItem(service)

    override suspend fun read(): ByteArray? = withContext(Dispatchers.IO) { item.read() }

    override suspend fun write(secret: ByteArray): Unit = withContext(Dispatchers.IO) { item.write(secret) }

    override suspend fun clear(): Unit = withContext(Dispatchers.IO) { item.delete() }

    companion object {
        private const val INSTALLED = "keychain.installed"
        private val log = WhspLog.logger(LogTag.SECRETS)

        /**
         * Puts the Keychain in order before anything reads it, each time the app starts. The first time this install starts, what
         * an earlier install left is deleted (the session and the push keys): keychain items may outlive the app, the user defaults
         * (where the flag is) never do. After that, a session a build before the extension kept in the app's own access group is
         * moved into the shared one, so that person stays signed in and their pushes open.
         */
        fun prepare(
            defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
            service: String = KeychainItem.SESSION,
            pushKeys: String = KeychainItem.PUSH_KEYS,
        ) {
            val session = KeychainItem(service)
            try {
                if (!defaults.boolForKey(INSTALLED)) {
                    session.adopt()
                    session.delete()
                    KeychainItem(pushKeys).delete()
                    defaults.setBool(true, INSTALLED)
                } else if (session.adopt()) {
                    log.i { "the session moved into the keychain group the extension shares" }
                }
            } catch (e: KeychainException) {
                // A build without the App Group's entitlement (unsigned) has no such keychain: it starts, and signs in each time.
                log.w(e) { "the keychain couldn't be put in order" }
            }
        }
    }
}
