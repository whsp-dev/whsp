package dev.whsp.push

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessGroup
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitAll
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnAttributes
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.darwin.OSStatus
import platform.posix.memcpy

/**
 * One generic-password item of the Keychain, holding a secret whole (docs/IOS.md §2.2): the signed-in session ([SESSION]) or
 * this install's push keys ([PUSH_KEYS]). The Keychain is already an encrypted store under the device's own keys, so nothing is
 * sealed first. An item is readable after the phone's first unlock since it started, so the Notification Service Extension reads
 * it while the phone is locked, and is never in a backup restored to another phone.
 *
 * Items live in [group], the App Group the app and its extension both belong to, used as their keychain access group: what one
 * writes the other reads. Builds before the extension kept the session in the app's own default group; [adopt] brings it over.
 */
@OptIn(ExperimentalForeignApi::class)
class KeychainItem(private val service: String, private val group: String = APP_GROUP) {
    /** What [write] last saved, or null when there is nothing. */
    fun read(): ByteArray? = query().use { query ->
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

    /** Keeps [secret]: in place when there is an item, so it is replaced whole as Android's rename does; else added. */
    fun write(secret: ByteArray) {
        val data = secret.toNSData()
        val status = query().use { query ->
            Query().use { change ->
                change.put(kSecValueData, data)
                change.put(kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                SecItemUpdate(query.dictionary, change.dictionary)
            }
        }
        when (status) {
            errSecSuccess -> Unit
            errSecItemNotFound -> query().use { item ->
                item.put(kSecValueData, data)
                item.put(kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                SecItemAdd(item.dictionary, null).let { if (it != errSecSuccess) fail(KeychainCall.Add, it) }
            }
            else -> fail(KeychainCall.Update, status)
        }
    }

    /** Deletes the item; deleting nothing is fine. */
    fun delete() {
        val status = query().use { SecItemDelete(it.dictionary) }
        if (status != errSecSuccess && status != errSecItemNotFound) fail(KeychainCall.Delete, status)
    }

    /**
     * Moves into this item what an item of the same service holds in another access group the app reads, when this one is empty,
     * and deletes those either way: the session a build before the extension kept in the app's own group carries on in the shared
     * one. True when something moved.
     */
    fun adopt(): Boolean {
        val strays = everywhere().filter { it.first != group }
        if (strays.isEmpty()) return false
        val moved = read() == null
        if (moved) write(strays.first().second)
        strays.forEach { (other, _) -> KeychainItem(service, other).delete() }
        return moved
    }

    /** The service's items in every access group the app reads, each with its group: a query that names none matches them all. */
    private fun everywhere(): List<Pair<String, ByteArray>> = query(anyGroup = true).use { query ->
        query.put(kSecReturnAttributes, kCFBooleanTrue)
        query.put(kSecReturnData, kCFBooleanTrue)
        query.put(kSecMatchLimit, kSecMatchLimitAll)
        val groupKey = CFBridgingRelease(CFRetain(kSecAttrAccessGroup)) as String
        val dataKey = CFBridgingRelease(CFRetain(kSecValueData)) as String
        memScoped {
            val result = alloc<CFTypeRefVar>()
            when (val status = SecItemCopyMatching(query.dictionary, result.ptr)) {
                errSecSuccess -> (CFBridgingRelease(result.value) as? List<*>).orEmpty().mapNotNull { found ->
                    val item = found as? Map<*, *>
                    val itemGroup = item?.get(groupKey) as? String
                    val data = item?.get(dataKey) as? NSData
                    if (itemGroup != null && data != null) itemGroup to data.toByteArray() else null
                }
                errSecItemNotFound -> emptyList()
                else -> fail(KeychainCall.Read, status)
            }
        }
    }

    private fun query(anyGroup: Boolean = false): Query = Query().apply {
        put(kSecClass, kSecClassGenericPassword)
        put(kSecAttrService, service)
        put(kSecAttrAccount, ACCOUNT)
        if (!anyGroup) put(kSecAttrAccessGroup, group)
    }

    companion object {
        /** The App Group of the app and its Notification Service Extension, also their keychain access group. */
        const val APP_GROUP = "group.dev.whsp.app"

        /** The signed-in session's item. */
        const val SESSION = "dev.whsp.session"

        /** The item of this install's push keys. */
        const val PUSH_KEYS = "dev.whsp.push"

        /**
         * The update mark: the minimum version the server needs, kept while this app is under it (design/force-update.md, Push), so
         * the extension, which opens most pushes without the server, knows to show the update notice. Not a secret.
         */
        const val UPDATE = "dev.whsp.update"

        // One account in each service.
        private const val ACCOUNT = "session"
    }
}

/** A Security framework query or attribute dictionary, for one call: CF types as they are, Foundation objects bridged. */
@OptIn(ExperimentalForeignApi::class)
private class Query : AutoCloseable {
    val dictionary: CFMutableDictionaryRef? =
        CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)

    fun put(key: CFStringRef?, value: CFTypeRef?) = CFDictionaryAddValue(dictionary, key, value)

    // The dictionary retains what it holds, so the bridged reference is released at once.
    fun put(key: CFStringRef?, value: Any) {
        val bridged = CFBridgingRetain(value)
        CFDictionaryAddValue(dictionary, key, bridged)
        CFRelease(bridged)
    }

    override fun close() = CFRelease(dictionary)
}

/** The Security framework call that failed, named in [KeychainException]'s message for the logs. */
enum class KeychainCall { Read, Add, Update, Delete }

/** A Keychain call failed with [status], an `OSStatus` (`errSec…`): the platform's error, for the logs and never shown. */
class KeychainException(val call: KeychainCall, val status: OSStatus) : Exception() {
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
