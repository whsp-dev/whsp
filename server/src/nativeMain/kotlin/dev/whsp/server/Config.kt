package dev.whsp.server

import dev.whsp.core.MinVersions
import dev.whsp.core.Versions
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspProtocol
import kotlinx.cinterop.toKString
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import platform.posix.getenv

/** Wall clock in epoch milliseconds; tests pass a fixed or stepped one. */
fun interface Clock {
    fun nowMs(): Long

    companion object {
        val System = Clock { kotlin.time.Clock.System.now().toEpochMilliseconds() }
    }
}

/**
 * Run-time settings, from `WHSP_*` environment variables (flags `--host` / `--port` override those two):
 *
 * - `WHSP_HOST` (`127.0.0.1`), `WHSP_PORT` (`8080`)
 * - `WHSP_DATA_DIR` (`./data`): where `whsp.db` lives
 * - `WHSP_ALLOW_SIGNUP` (`true`): set `false` on a private server once your own account exists
 * - `WHSP_TURNSTILE_SITE_KEY` + `WHSP_TURNSTILE_SECRET`: require a Cloudflare Turnstile pass on signup (both or neither)
 * - `WHSP_WEB_DIR`: a built `web/` (`web/build`) to serve the site and `/app` from the same origin
 * - `WHSP_CORS_ORIGINS`: comma-separated origins allowed to call the API from a browser on another origin
 * - `WHSP_TRUSTED_PROXIES`: comma-separated reverse-proxy addresses or IPv4 ranges whose `Forwarded` / `X-Forwarded-For` name the
 *   client (for rate limits); unset, the address that connected is the client
 * - `WHSP_MAX_TTL` (`7d`): the longest a message is kept, in hours or days (`24h`, `14d`), from `1h` up to `30d`; a publisher
 *   asking for longer gets this
 * - `WHSP_MAX_TOPICS` (`100`): the most topics one account may register, `1` to `100`
 * - `WHSP_MAX_DEVICES` (`20`): the most devices and browsers one account may register for push, `1` to `100`, or `none` for no cap
 * - `WHSP_DAILY_MESSAGES` (unset, no cap): the most messages one account's topics take in a UTC day
 * - The four caps above are the free plan's, and every account's on a server that sells nothing. `WHSP_STRIPE_WEBHOOK_SECRET` (the
 *   Stripe webhook endpoint's `whsec_` secret) sells Pro ([Payments]): `WHSP_STRIPE_MONTHLY_LINK` and `WHSP_STRIPE_YEARLY_LINK` are the
 *   two payment links clients open, and `WHSP_PRO_MAX_TOPICS` (`100`), `WHSP_PRO_MAX_DEVICES` (`20`), `WHSP_PRO_DAILY_MESSAGES` (`5000`)
 *   and `WHSP_PRO_MAX_TTL` (`7d`) Pro's caps, read like the free ones
 * - `WHSP_ADMIN_EMAIL`: the account that may read `GET /v1/admin/accounts`; unset, nobody may. It's Pro without paying
 * - `WHSP_PRO_EMAILS`: comma-separated addresses whose accounts are Pro without paying, for as long as they're listed. With it or
 *   `WHSP_ADMIN_EMAIL`, a server that sells nothing has Pro's caps too, for those accounts alone
 * - `WHSP_FCM_CREDENTIALS`: a Firebase service account's JSON file, to wake phones through FCM; unset, push is off
 * - `WHSP_FCM_PROJECT`: the Firebase project the app's tokens belong to, when not the service account's own `project_id`
 * - `WHSP_APNS_KEY`, `WHSP_APNS_KEY_ID`, `WHSP_APNS_TEAM_ID`, `WHSP_APNS_TOPIC`: the team's APNs key (the `.p8` file's path), that
 *   key's id, the Apple team's id and the app's bundle id, to push to iPhones through APNs; all four or none, and unset, iPhones
 *   get nothing
 * - `WHSP_PUSH_CONTACT` (`https://whsp.dev`): a `mailto:` or `https:` URL browsers' push services may use to reach this server's owner
 * - `WHSP_APPLE_APP_IDS`, `WHSP_ANDROID_APPS`: the apps password managers may fill this domain's passwords in ([AppAssociation])
 * - `WHSP_MIN_ANDROID_VERSION`, `WHSP_MIN_IOS_VERSION`, `WHSP_MIN_CLI_VERSION`, `WHSP_MIN_BRIDGE_VERSION` (unset, no minimum): the
 *   oldest version (`major.minor.patch`) of each platform's client the server takes; an older one is told to update
 */
data class ServerConfig(
    val host: String = "127.0.0.1",
    val port: Int = 8080,
    val dataDir: String = "data",
    val allowSignup: Boolean = true,
    val turnstileSiteKey: String? = null,
    val turnstileSecret: String? = null,
    val webDir: String? = null,
    val corsOrigins: List<String> = emptyList(),
    val trustedProxies: List<String> = emptyList(),
    val maxTtlSeconds: Int = WhspProtocol.MAX_TTL_SECONDS,
    val maxTopics: Int = WhspProtocol.MAX_TOPICS_PER_ACCOUNT,
    val maxDevices: Int? = WhspProtocol.MAX_DEVICES_PER_ACCOUNT,
    val dailyMessages: Int? = null,
    val stripeWebhookSecret: String? = null,
    val upgradeMonthlyUrl: String? = null,
    val upgradeYearlyUrl: String? = null,
    val pro: PlanLimits = PRO_DEFAULTS,
    val adminEmail: String? = null,
    val proEmails: Set<String> = emptySet(),
    val fcm: FcmSettings? = null,
    val apns: ApnsSettings? = null,
    val pushContact: String = DEFAULT_PUSH_CONTACT,
    val appAssociation: AppAssociation = AppAssociation(),
    val minVersions: MinVersions = MinVersions(),
) {
    init {
        require((turnstileSiteKey == null) == (turnstileSecret == null)) {
            "Set both WHSP_TURNSTILE_SITE_KEY and WHSP_TURNSTILE_SECRET, or neither"
        }
        require(maxTtlSeconds in WhspProtocol.MIN_TTL_SECONDS..WhspProtocol.MAX_TTL_CEILING_SECONDS) {
            "WHSP_MAX_TTL must be from 1h to 30d"
        }
        require(maxTopics in 1..WhspProtocol.MAX_TOPICS_PER_ACCOUNT) { "WHSP_MAX_TOPICS must be from 1 to ${WhspProtocol.MAX_TOPICS_PER_ACCOUNT}" }
        require(maxDevices == null || maxDevices in 1..MAX_DEVICES_CEILING) { "WHSP_MAX_DEVICES must be from 1 to $MAX_DEVICES_CEILING, or none" }
        require(dailyMessages == null || dailyMessages in 1..MAX_DAILY_MESSAGES) {
            "WHSP_DAILY_MESSAGES must be from 1 to $MAX_DAILY_MESSAGES"
        }
        require(stripeWebhookSecret != null || (upgradeMonthlyUrl == null && upgradeYearlyUrl == null)) {
            "WHSP_STRIPE_MONTHLY_LINK and WHSP_STRIPE_YEARLY_LINK need WHSP_STRIPE_WEBHOOK_SECRET, or a payment would make no Pro"
        }
        require((upgradeMonthlyUrl == null) == (upgradeYearlyUrl == null)) {
            "WHSP_STRIPE_MONTHLY_LINK and WHSP_STRIPE_YEARLY_LINK go together: set both or neither"
        }
        require(listOfNotNull(upgradeMonthlyUrl, upgradeYearlyUrl).all { it.startsWith("https://") }) {
            "WHSP_STRIPE_MONTHLY_LINK and WHSP_STRIPE_YEARLY_LINK must be https: URLs"
        }
        require(pro.maxTopics in 1..WhspProtocol.MAX_TOPICS_PER_ACCOUNT) { "WHSP_PRO_MAX_TOPICS must be from 1 to ${WhspProtocol.MAX_TOPICS_PER_ACCOUNT}" }
        require(pushContact.startsWith("mailto:") || pushContact.startsWith("https://")) {
            "WHSP_PUSH_CONTACT must be a mailto: or https: URL"
        }
    }

    /** The free plan's caps: the `WHSP_MAX_*` and `WHSP_DAILY_MESSAGES` settings. */
    val free: PlanLimits get() = PlanLimits(maxTopics, maxDevices, dailyMessages, maxTtlSeconds)

    /** Whether this server sells Pro: only with Stripe's webhook secret, so a payment can make one. */
    val sellsPro: Boolean get() = stripeWebhookSecret != null

    /** The accounts that are Pro without paying: `WHSP_PRO_EMAILS` and the admin. */
    val grantedEmails: Set<String> get() = proEmails + setOfNotNull(adminEmail)

    fun plans(database: WhspDatabase, clock: Clock): Plans = Plans(database, free, pro.takeIf { sellsPro || grantedEmails.isNotEmpty() }, clock, grantedEmails)

    companion object {
        /** Pro's caps when its settings are unset (PLAN.md, Limits). */
        val PRO_DEFAULTS = PlanLimits(
            maxTopics = WhspProtocol.MAX_TOPICS_PER_ACCOUNT,
            maxDevices = PRO_MAX_DEVICES,
            dailyMessages = PRO_DAILY_MESSAGES,
            maxTtlSeconds = WhspProtocol.MAX_TTL_SECONDS,
        )
        private const val PRO_MAX_DEVICES = WhspProtocol.MAX_DEVICES_PER_ACCOUNT
        private const val PRO_DAILY_MESSAGES = 5_000

        /** A yes-or-no setting that is on unless it says `false`, `0` or `no`. */
        private fun onUnlessOff(value: String?): Boolean = value?.lowercase()?.let { it !in setOf("false", "0", "no") } ?: true

        /** `WHSP_PRO_EMAILS`, normalised as sign-up stores an address, so the list matches however it's written. */
        fun proEmails(value: String?): Set<String> {
            val emails = value?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            emails.firstOrNull { '@' !in it }?.let { throw IllegalArgumentException("WHSP_PRO_EMAILS: $it is not an email address") }
            return emails.map(WhspAccountCrypto::normalizeEmail).toSet()
        }

        fun fromEnvironment(args: Array<String>): ServerConfig {
            fun env(name: String): String? = getenv(name)?.toKString()?.trim()?.ifEmpty { null }
            fun list(value: String?): List<String> = value?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

            var host = env("WHSP_HOST") ?: "127.0.0.1"
            var port = env("WHSP_PORT")?.toIntOrNull() ?: 8080
            var idx = 0
            while (idx < args.size) {
                when (args[idx]) {
                    "--host" -> if (idx + 1 < args.size) host = args[++idx]
                    "--port" -> if (idx + 1 < args.size) port = args[++idx].toIntOrNull() ?: port
                }
                idx++
            }
            val trustedProxies = list(env("WHSP_TRUSTED_PROXIES"))
            trustedProxies.firstOrNull { !TrustedProxies.isValidEntry(it) }?.let {
                throw IllegalArgumentException("WHSP_TRUSTED_PROXIES: $it is not an address or an IPv4 range like 10.0.0.0/8")
            }
            return ServerConfig(
                host = host,
                port = port,
                dataDir = env("WHSP_DATA_DIR") ?: "data",
                allowSignup = onUnlessOff(env("WHSP_ALLOW_SIGNUP")),
                turnstileSiteKey = env("WHSP_TURNSTILE_SITE_KEY"),
                turnstileSecret = env("WHSP_TURNSTILE_SECRET"),
                webDir = env("WHSP_WEB_DIR"),
                corsOrigins = list(env("WHSP_CORS_ORIGINS")).map { it.trimEnd('/') },
                trustedProxies = trustedProxies,
                maxTtlSeconds = parseMaxTtl(env("WHSP_MAX_TTL")),
                maxTopics = count("WHSP_MAX_TOPICS", env("WHSP_MAX_TOPICS"), WhspProtocol.MAX_TOPICS_PER_ACCOUNT)
                    ?: WhspProtocol.MAX_TOPICS_PER_ACCOUNT,
                maxDevices = countOrNone("WHSP_MAX_DEVICES", env("WHSP_MAX_DEVICES"), MAX_DEVICES_CEILING, WhspProtocol.MAX_DEVICES_PER_ACCOUNT),
                dailyMessages = count("WHSP_DAILY_MESSAGES", env("WHSP_DAILY_MESSAGES"), MAX_DAILY_MESSAGES),
                stripeWebhookSecret = env("WHSP_STRIPE_WEBHOOK_SECRET"),
                upgradeMonthlyUrl = env("WHSP_STRIPE_MONTHLY_LINK"),
                upgradeYearlyUrl = env("WHSP_STRIPE_YEARLY_LINK"),
                pro = PlanLimits(
                    maxTopics = count("WHSP_PRO_MAX_TOPICS", env("WHSP_PRO_MAX_TOPICS"), WhspProtocol.MAX_TOPICS_PER_ACCOUNT) ?: PRO_DEFAULTS.maxTopics,
                    maxDevices = countOrNone("WHSP_PRO_MAX_DEVICES", env("WHSP_PRO_MAX_DEVICES"), MAX_DEVICES_CEILING, PRO_MAX_DEVICES),
                    dailyMessages = count("WHSP_PRO_DAILY_MESSAGES", env("WHSP_PRO_DAILY_MESSAGES"), MAX_DAILY_MESSAGES) ?: PRO_DAILY_MESSAGES,
                    maxTtlSeconds = env("WHSP_PRO_MAX_TTL")?.let(::parseMaxTtl) ?: PRO_DEFAULTS.maxTtlSeconds,
                ),
                adminEmail = env("WHSP_ADMIN_EMAIL")?.let(WhspAccountCrypto::normalizeEmail),
                proEmails = proEmails(env("WHSP_PRO_EMAILS")),
                fcm = fcmSettings(env("WHSP_FCM_CREDENTIALS"), env("WHSP_FCM_PROJECT")),
                apns = apnsSettings(env("WHSP_APNS_KEY"), env("WHSP_APNS_KEY_ID"), env("WHSP_APNS_TEAM_ID"), env("WHSP_APNS_TOPIC")),
                pushContact = env("WHSP_PUSH_CONTACT") ?: DEFAULT_PUSH_CONTACT,
                appAssociation = AppAssociation.parse(env("WHSP_APPLE_APP_IDS"), env("WHSP_ANDROID_APPS")),
                minVersions = MinVersions(
                    android = minVersion("WHSP_MIN_ANDROID_VERSION", env("WHSP_MIN_ANDROID_VERSION")),
                    ios = minVersion("WHSP_MIN_IOS_VERSION", env("WHSP_MIN_IOS_VERSION")),
                    cli = minVersion("WHSP_MIN_CLI_VERSION", env("WHSP_MIN_CLI_VERSION")),
                    bridge = minVersion("WHSP_MIN_BRIDGE_VERSION", env("WHSP_MIN_BRIDGE_VERSION")),
                ),
            )
        }

        /** Push through FCM when [credentialsPath] names a service-account file; null (push off) when it's unset. */
        fun fcmSettings(credentialsPath: String?, project: String?): FcmSettings? {
            if (credentialsPath == null) {
                require(project == null) { "WHSP_FCM_PROJECT needs WHSP_FCM_CREDENTIALS" }
                return null
            }
            val text = try {
                SystemFileSystem.source(Path(credentialsPath)).buffered().use { it.readString() }
            } catch (_: IOException) {
                throw IllegalArgumentException("WHSP_FCM_CREDENTIALS: can't read $credentialsPath")
            }
            val account = ServiceAccount.parse(text)
            // Read the key now, so a broken one stops the server at startup rather than at the first wake-up.
            Rs256Signer(account.privateKey)
            return FcmSettings(account, project ?: account.projectId)
        }

        /**
         * Push through APNs when all four settings are there ([keyPath] names the team's `.p8` key); null (iPhones get nothing)
         * when none is. Some but not all is a mistake, said at startup.
         */
        fun apnsSettings(keyPath: String?, keyId: String?, teamId: String?, topic: String?): ApnsSettings? {
            val given = listOfNotNull(keyPath, keyId, teamId, topic)
            if (given.isEmpty()) return null
            require(given.size == APNS_SETTINGS) { "Set all of WHSP_APNS_KEY, WHSP_APNS_KEY_ID, WHSP_APNS_TEAM_ID and WHSP_APNS_TOPIC, or none" }
            // All four are there, in the order they came.
            val (path, key, team) = given
            val pem = try {
                SystemFileSystem.source(Path(path)).buffered().use { it.readString() }
            } catch (_: IOException) {
                throw IllegalArgumentException("WHSP_APNS_KEY: can't read $path")
            }
            val settings = ApnsSettings(pem, key, team, given.last())
            // Read the key now, so a broken one stops the server at startup rather than at the first wake-up.
            ApnsProviderToken(settings)
            return settings
        }

        /**
         * `WHSP_MAX_TTL`: whole hours (`24h`) or days (`14d`), from an hour to 30 days, 7 days when unset. A longer lifetime is
         * shortened to it.
         */
        fun parseMaxTtl(text: String?): Int {
            if (text == null) return WhspProtocol.MAX_TTL_SECONDS
            val unit = when (text.lastOrNull()?.lowercaseChar()) {
                'h' -> SECONDS_PER_HOUR
                'd' -> SECONDS_PER_DAY
                else -> null
            }
            val seconds = unit?.let { text.dropLast(1).toIntOrNull()?.toLong()?.times(it) }
            if (seconds == null || seconds !in WhspProtocol.MIN_TTL_SECONDS..WhspProtocol.MAX_TTL_CEILING_SECONDS) {
                throw IllegalArgumentException("WHSP_MAX_TTL: $text is not from 1h to 30d, in hours or days (like 24h or 14d)")
            }
            return seconds.toInt()
        }

        /** The version [name] is set to (`major.minor.patch`); null, no minimum, when it's unset. */
        fun minVersion(name: String, text: String?): String? = text?.also {
            require(Versions.isValid(it)) { "$name: $it is not a version like 1.3.0" }
        }

        /** The whole number [name] is set to, from 1 to [max]; null when it's unset. */
        fun count(name: String, text: String?, max: Int): Int? = text?.let {
            it.toIntOrNull()?.takeIf { n -> n in 1..max } ?: throw IllegalArgumentException("$name: $it is not a whole number from 1 to $max")
        }

        /** [count], with `none` for no cap (null) and [default] when unset. */
        fun countOrNone(name: String, text: String?, max: Int, default: Int): Int? = when (text?.trim()?.lowercase()) {
            null -> default
            NO_CAP -> null
            else -> count(name, text, max)
        }

        /** What `WHSP_MAX_DEVICES` takes for no cap. */
        const val NO_CAP = "none"

        /** The most `WHSP_MAX_DEVICES` and `WHSP_DAILY_MESSAGES` take. */
        const val MAX_DEVICES_CEILING = 100
        const val MAX_DAILY_MESSAGES = 1_000_000

        /** Who a push service may write to about this server's web pushes, unless `WHSP_PUSH_CONTACT` says. */
        const val DEFAULT_PUSH_CONTACT = "https://whsp.dev"

        private const val APNS_SETTINGS = 4
        private const val SECONDS_PER_HOUR = 3_600L
        private const val SECONDS_PER_DAY = 86_400L
    }
}
