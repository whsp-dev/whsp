package dev.whsp.server

import dev.whsp.core.AccountPlan
import dev.whsp.core.AccountStatus
import dev.whsp.core.AdminAccount
import dev.whsp.core.AdminAccountList
import dev.whsp.core.AdminPayment
import dev.whsp.core.AdminSubscription
import dev.whsp.core.AdminTotals
import dev.whsp.core.WhspAccountCrypto

/**
 * What an account sees of its plan (`GET /v1/account`), and the admin's list of every account (`GET /v1/admin/accounts`), open only
 * to the account whose address is [adminEmail]. Both are metadata and counts: never a vault, key or message.
 */
class AccountOverview(
    private val database: WhspDatabase,
    private val plans: Plans,
    private val relay: RelayStore,
    private val adminEmail: String?,
    private val clock: Clock = Clock.System,
) {
    private val q get() = database.q

    suspend fun status(session: AuthedSession): AccountStatus {
        val account = q.accountById(session.accountId).executeAsOneOrNull() ?: unauthorized("invalid_token", "Sign in again")
        val plan = plans.current(account.id)
        return AccountStatus(
            accountId = account.id,
            email = account.email,
            createdAtMs = account.created_at_ms,
            plan = plan.name,
            planEndsAtMs = plan.untilMs,
            renews = plan.renews,
            planGranted = plan.granted,
            maxTopicCount = plan.limits.maxTopics,
            maxDeviceCount = plan.limits.maxDevices,
            maxDailyMessageCount = plan.limits.dailyMessages,
            maxTtlSeconds = plan.limits.maxTtlSeconds,
            topicCount = q.countTopicsForAccount(account.id).executeAsOne().toInt(),
            todayMessageCount = relay.messagesToday(account.id),
            admin = isAdmin(session),
        )
    }

    /** Every account, oldest first, with totals; `404 not_found` for anyone but the admin, so the route doesn't announce itself. */
    fun adminList(session: AuthedSession): AdminAccountList {
        if (!isAdmin(session)) notFound("not_found", "Not found")
        val hour = clock.nowMs() / RelayStore.MS_PER_HOUR
        fun since(hours: Long) = q.publishedSince(hour - hours + 1).executeAsList().associate { it.account_id to it.total }
        val day = since(HOURS_PER_DAY)
        val week = since(HOURS_PER_DAY * DAYS_PER_WEEK)
        val month = since(RelayStore.PUBLISH_HOURS_KEPT)
        val accounts = q.adminAccounts().executeAsList().map { row ->
            val plan = plans.current(row.id)
            AdminAccount(
                id = row.id,
                email = row.email,
                createdAtMs = row.created_at_ms,
                lastActiveAtMs = row.last_active_at_ms,
                plan = plan.name,
                interval = row.interval,
                planEndsAtMs = plan.untilMs,
                renews = plan.renews,
                planGranted = plan.granted,
                stripeCustomerId = row.stripe_customer_id,
                topicCount = row.topic_count.toInt(),
                deviceCount = row.device_count.toInt(),
                dayMessageCount = day[row.id] ?: 0L,
                weekMessageCount = week[row.id] ?: 0L,
                monthMessageCount = month[row.id] ?: 0L,
            )
        }
        val pro = accounts.filter { it.plan == AccountPlan.PRO }
        val totals = AdminTotals(
            accountCount = accounts.size,
            proAccountCount = pro.size,
            monthlyCount = pro.count { it.interval == Payments.INTERVAL_MONTH },
            yearlyCount = pro.count { it.interval == Payments.INTERVAL_YEAR },
            topicCount = accounts.sumOf { it.topicCount.toLong() },
            deviceCount = accounts.sumOf { it.deviceCount.toLong() },
            dayMessageCount = day.values.sum(),
            weekMessageCount = week.values.sum(),
            monthMessageCount = month.values.sum(),
        )
        val unmatched = q.unmatchedPayments().executeAsList().map {
            AdminPayment(it.id, it.customer_id, it.amount_cents, it.currency, it.paid_at_ms, accountDeleted = it.account_deleted == 1L)
        }
        val billingDeleted = q.liveDeletedSubscriptions().executeAsList().map { AdminSubscription(it.id, it.customer_id) }
        return AdminAccountList(accounts, totals, unmatched, billingDeleted)
    }

    private fun isAdmin(session: AuthedSession): Boolean = adminEmail != null && WhspAccountCrypto.normalizeEmail(session.email) == adminEmail

    private companion object {
        const val HOURS_PER_DAY = 24L
        const val DAYS_PER_WEEK = 7L
    }
}
