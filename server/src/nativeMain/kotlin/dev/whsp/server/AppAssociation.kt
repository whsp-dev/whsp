package dev.whsp.server

import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The apps this server's domain vouches for, so password managers offer its accounts' saved passwords in them: iOS reads
 * `/.well-known/apple-app-site-association` (`webcredentials`), Android `/.well-known/assetlinks.json` (Digital Asset Links). Both
 * are served only when set: a self-hosted server names the apps built for it, or none.
 */
data class AppAssociation(val appleAppIds: List<String> = emptyList(), val androidApps: List<AndroidApp> = emptyList()) {
    /** An Android app by its package and the SHA-256 fingerprint of a certificate it's signed with (upper-case, colon-separated). */
    data class AndroidApp(val packageName: String, val certFingerprint: String)

    init {
        appleAppIds.firstOrNull { !APPLE_APP_ID.matches(it) }?.let {
            throw IllegalArgumentException("WHSP_APPLE_APP_IDS: $it is not a team id and a bundle id, like ABCDE12345.dev.whsp.app")
        }
        androidApps.firstOrNull { !ANDROID_PACKAGE.matches(it.packageName) || !FINGERPRINT.matches(it.certFingerprint) }?.let {
            throw IllegalArgumentException(
                "WHSP_ANDROID_APPS: ${it.packageName}=${it.certFingerprint} is not a package and a certificate's SHA-256, " +
                    "like dev.whsp.app=14:6D:…:2C (32 bytes in hex)",
            )
        }
    }

    /** iOS's file: the apps whose password AutoFill may offer this domain's passwords; null when none is set. */
    fun appleSiteAssociation(): String? = appleAppIds.takeIf { it.isNotEmpty() }?.let { ids ->
        buildJsonObject {
            putJsonObject("webcredentials") { putJsonArray("apps") { ids.forEach { add(it) } } }
        }.toString()
    }

    /** Android's file: each package with the certificates it's signed with, sharing this domain's logins; null when none is set. */
    fun assetLinks(): String? = androidApps.takeIf { it.isNotEmpty() }?.let { apps ->
        buildJsonArray {
            apps.groupBy({ it.packageName }, { it.certFingerprint }).forEach { (packageName, fingerprints) ->
                addJsonObject {
                    putJsonArray("relation") { add(GET_LOGIN_CREDS) }
                    putJsonObject("target") {
                        put("namespace", "android_app")
                        put("package_name", packageName)
                        putJsonArray("sha256_cert_fingerprints") { fingerprints.distinct().forEach { add(it) } }
                    }
                }
            }
        }.toString()
    }

    companion object {
        /**
         * The association `WHSP_APPLE_APP_IDS` and `WHSP_ANDROID_APPS` name: comma-separated `TEAMID.bundle.id`, and comma-separated
         * `package=SHA256` (a package signed with several certificates comes once for each).
         */
        fun parse(appleAppIds: String?, androidApps: String?): AppAssociation = AppAssociation(
            appleAppIds = list(appleAppIds),
            androidApps = list(androidApps).map { entry ->
                AndroidApp(entry.substringBefore('=').trim(), entry.substringAfter('=', missingDelimiterValue = "").trim().uppercase())
            },
        )

        private fun list(value: String?): List<String> = value?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

        private const val GET_LOGIN_CREDS = "delegate_permission/common.get_login_creds"
        private val APPLE_APP_ID = Regex("[A-Z0-9]{10}\\.[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*")
        private val ANDROID_PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
        private val FINGERPRINT = Regex("([0-9A-F]{2}:){31}[0-9A-F]{2}")
    }
}
