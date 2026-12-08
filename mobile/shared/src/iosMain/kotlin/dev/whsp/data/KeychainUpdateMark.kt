package dev.whsp.data

import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import dev.whsp.push.KeychainException
import dev.whsp.push.KeychainItem

/**
 * The update mark in the keychain item the app shares with the Notification Service Extension ([KeychainItem.UPDATE]): the
 * minimum version as text while this app is under it, no item once it's current. A keychain that refuses is logged: the
 * extension then reads pushes as before, and still learns from a refused fetch.
 */
class KeychainUpdateMark(service: String = KeychainItem.UPDATE) : UpdateMark {
    private val item = KeychainItem(service)

    override fun keep(minimum: String?) {
        try {
            if (minimum == null) item.delete() else item.write(minimum.encodeToByteArray())
        } catch (e: KeychainException) {
            log.w(e) { "the update mark couldn't be kept" }
        }
    }

    private companion object {
        val log = WhspLog.logger(LogTag.SESSION)
    }
}
