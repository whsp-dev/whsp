package dev.whsp.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.darwin.OSStatus
import platform.posix.memcpy

/**
 * The Keychain's twin of [KeystoreSecretStore] (docs/IOS.md §2.2): one generic-password item holding the record whole. The
 * Keychain is already an encrypted store under the device's own keys, so nothing is sealed here first. The item is readable after
 * the phone's first unlock since it started (the push phase's extension will read it while the phone is locked), and is never in a
 * backup restored to another phone.
 *
 * The push phase moves the item into a keychain access group shared with the Notification Service Extension
 * (`kSecAttrAccessGroup`); until then it is the app's alone.
 */
@OptIn(ExperimentalForeignApi::class)
class KeychainSecretStore(private val service: String = SERVICE) : SecretStore {
    override suspend fun read(): ByteArray? = withContext(Dispatchers.IO) { copy() }

    override suspend fun write(secret: ByteArray): Unit = withContext(Dispatchers.IO) { save(secret) }

    override suspend fun clear(): Unit = withContext(Dispatchers.IO) { delete() }

    private fun copy(): ByteArray? = Query(service).use { query ->
        query.put(kSecReturnData, kCFBooleanTrue)
        query.put(kSecMatchLimit, kSecMatchLimitOne)
        memScoped {
            val result = alloc<CFTypeRefVar>()
            when (val status = SecItemCopyMatching(query.dictionary, result.ptr)) {
                errSecSuccess -> (CFBridgingRelease(result.value) as? NSData)?.toByteArray()
                errSecItemNotFound -> null
                else -> fail(KeychainCall.Read, status)
            }
        }
    }

    // In place when there is one, so the item is replaced whole as Android's rename does; else added.
    private fun save(secret: ByteArray) {
        val data = secret.toNSData()
        val status = Query(service).use { query ->
            Query().use { change ->
                change.put(kSecValueData, data)
                change.put(kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                SecItemUpdate(query.dictionary, change.dictionary)
            }
        }
        when (status) {
            errSecSuccess -> Unit
            errSecItemNotFound -> Query(service).use { item ->
                item.put(kSecValueData, data)
                item.put(kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                SecItemAdd(item.dictionary, null).let { if (it != errSecSuccess) fail(KeychainCall.Add, it) }
            }
            else -> fail(KeychainCall.Update, status)
        }
    }

    internal fun delete() {
        val status = Query(service).use { SecItemDelete(it.dictionary) }
        if (status != errSecSuccess && status != errSecItemNotFound) fail(KeychainCall.Delete, status)
    }

    companion object {
        /** The item's service; one account in it. */
        internal const val SERVICE = "dev.whsp.session"

        private const val INSTALLED = "keychain.installed"

        /**
         * Deletes what an earlier install of the app left in the Keychain, the first time this install starts: keychain items may
         * outlive the app, the user defaults (where the flag is) never do. Before anything reads the store.
         */
        fun forgetAfterInstall(defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults, service: String = SERVICE) {
            if (defaults.boolForKey(INSTALLED)) return
            KeychainSecretStore(service).delete()
            defaults.setBool(true, INSTALLED)
        }
    }
}

/** A Security framework query or attribute dictionary, for one call: CF types as they are, Foundation objects bridged. */
@OptIn(ExperimentalForeignApi::class)
private class Query(service: String? = null) : AutoCloseable {
    val dictionary: CFMutableDictionaryRef? =
        CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)

    init {
        if (service != null) {
            put(kSecClass, kSecClassGenericPassword)
            put(kSecAttrService, service)
            put(kSecAttrAccount, ACCOUNT)
        }
    }

    fun put(key: CFStringRef?, value: CFTypeRef?) = CFDictionaryAddValue(dictionary, key, value)

    // The dictionary retains what it holds, so the bridged reference is released at once.
    fun put(key: CFStringRef?, value: Any) {
        val bridged = CFBridgingRetain(value)
        CFDictionaryAddValue(dictionary, key, bridged)
        CFRelease(bridged)
    }

    override fun close() = CFRelease(dictionary)
}

private const val ACCOUNT = "session"

/** The Security framework call that failed, named in [KeychainException]'s message for the logs. */
internal enum class KeychainCall { Read, Add, Update, Delete }

/** A Keychain call failed with [status], an `OSStatus` (`errSec…`): the platform's error, for the logs and never shown. */
internal class KeychainException(val call: KeychainCall, val status: OSStatus) : Exception() {
    override val message: String get() = "$call $status"
}

private fun fail(call: KeychainCall, status: OSStatus): Nothing = throw KeychainException(call, status)

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    return ByteArray(size).apply { usePinned { memcpy(it.addressOf(0), bytes, length) } }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun ByteArray.toNSData(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
