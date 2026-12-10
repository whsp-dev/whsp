package dev.whsp.server

import dev.whsp.core.AccountPlan
import dev.whsp.core.WhspProtocol
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * The caps one plan gives an account (docs/PROTOCOL.md §6): topics registered, devices getting push (null: no cap), messages its
 * topics take in a UTC day (null: no cap), and the longest a message is kept.
 */
data class PlanLimits(
    val maxTopics: Int = WhspProtocol.MAX_TOPICS_PER_ACCOUNT,
    val maxDevices: Int? = WhspProtocol.MAX_DEVICES_PER_ACCOUNT,
    val dailyMessages: Int? = null,
    val maxTtlSeconds: Int = WhspProtocol.MAX_TTL_SECONDS,
)

/**
 * What plan an account is on now, the caps it gives, the end of the period paid for, whether a live subscription renews it, and whether
 * the server gives it Pro without a payment ([granted]: its address is `WHSP_PRO_EMAILS`' or `WHSP_ADMIN_EMAIL`).
 */
data class CurrentPlan(val name: String, val limits: PlanLimits, val untilMs: Long?, val renews: Boolean, val granted: Boolean = false)

/**
 * Which caps each account has. A server that neither sells Pro nor gives it to anyone ([pro] null, every self-hosted one) gives every
 * account [free], as before plans. One that sells Pro (Stripe, [Payments]) gives Pro's caps to an account whose paid period hasn't
 * ended, or ended less than [GRACE_MS] ago while a subscription still renews (a card being retried).
 *
 * An account whose address is in [grantedEmails] (normalised) is Pro for as long as it's there, paid or not.
 *
 * Every cap reads [limitsFor] when it's checked, so a plan that starts or ends needs nothing done to the account's topics: a topic past
 * the cap, counted from the oldest, is paused for as long as it's past it ([RelayStore]).
 */
class Plans(
    private val database: WhspDatabase? = null,
    val free: PlanLimits = PlanLimits(),
    val pro: PlanLimits? = null,
    private val clock: Clock = Clock.System,
    private val grantedEmails: Set<String> = emptySet(),
) {
    /** The longest any plan keeps a message: how long a removal's tombstone is kept. */
    val longestTtlSeconds: Int get() = maxOf(free.maxTtlSeconds, pro?.maxTtlSeconds ?: 0)

    fun current(accountId: String): CurrentPlan {
        val subscriptions = if (pro == null) emptyList() else database?.q?.planSubscriptions(accountId)?.executeAsList().orEmpty()
        // Each subscription pays up to its latest invoice not refunded, and no later than it ended.
        val until = subscriptions.mapNotNull { sub -> sub.paid_until_ms?.let { paid -> minOf(paid, sub.ended_at_ms ?: paid) } }.maxOrNull()
        // Only one that will charge again gets the grace: a card being retried.
        val renews = subscriptions.any { it.ended_at_ms == null && it.status in ACTIVE_STATUSES && it.cancelling == 0L }
        return if (pro != null && isGranted(accountId)) {
            CurrentPlan(AccountPlan.PRO, pro, until, renews, granted = true)
        } else if (pro != null && isPro(until, renews, clock.nowMs())) {
            CurrentPlan(AccountPlan.PRO, pro, until, renews)
        } else {
            CurrentPlan(AccountPlan.FREE, free, until, renews)
        }
    }

    fun limitsFor(accountId: String): PlanLimits = current(accountId).limits

    /**
     * Whether [grantedEmails] has the account's address, looked up once per account: every cap check asks, and an account's address
     * never changes (nor is an id used again).
     */
    @OptIn(ExperimentalAtomicApi::class)
    private fun isGranted(accountId: String): Boolean {
        if (grantedEmails.isEmpty()) return false
        granted.load()[accountId]?.let { return it }
        val email = database?.q?.accountById(accountId)?.executeAsOneOrNull()?.email ?: return false
        return (email in grantedEmails).also { answer ->
            while (true) {
                val seen = granted.load()
                if (granted.compareAndSet(seen, seen + (accountId to answer))) break
            }
        }
    }

    @OptIn(ExperimentalAtomicApi::class)
    private val granted = AtomicReference(emptyMap<String, Boolean>())

    companion object {
        /** How long Pro lasts past the paid period while the subscription is live: Stripe retries a failed card for days. */
        const val GRACE_MS = 3 * 86_400_000L

        fun isPro(untilMs: Long?, subscriptionLive: Boolean, now: Long): Boolean = untilMs != null && now < untilMs + if (subscriptionLive) GRACE_MS else 0L

        /**
         * Stripe's statuses of a subscription that will charge again: null until an update says (a checkout's is active). `unpaid` and
         * `incomplete` won't retry by themselves, so they get no grace; `canceled` and `incomplete_expired` have ended.
         */
        private val ACTIVE_STATUSES = setOf(null, "active", "trialing", "past_due")
    }
}
