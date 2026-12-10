package dev.whsp.server

import dev.whsp.core.AccountPlan
import dev.whsp.core.AccountStatus
import dev.whsp.core.AccountTopicsResponse
import dev.whsp.core.AdminAccountList
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayError
import dev.whsp.core.RelayMessage
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.TopicKind
import dev.whsp.core.TopicRegistration
import dev.whsp.core.WhspCrypto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Plans per account, Pro bought through Stripe, paused topics, and the admin's list (docs/PROTOCOL.md §6, Plans). */
class PlansTest {
    private val free = PlanLimits(maxTopics = 2, maxDevices = 3, dailyMessages = 250, maxTtlSeconds = 86_400)
    private val selling = ServerConfig(
        maxTopics = free.maxTopics,
        maxDevices = free.maxDevices,
        dailyMessages = free.dailyMessages,
        maxTtlSeconds = free.maxTtlSeconds,
        stripeWebhookSecret = SECRET,
        upgradeMonthlyUrl = "https://buy.stripe.com/test_month",
        upgradeYearlyUrl = "https://buy.stripe.com/test_year",
        pro = PlanLimits(maxTopics = 4, maxDevices = 20, dailyMessages = 5_000, maxTtlSeconds = 604_800),
        adminEmail = "admin@example.com",
    )

    @Test
    fun `a server that sells nothing gives every account its caps and no way to pay`() = withServer(ServerConfig(maxTopics = 5)) { _, client ->
        val token = client.ownedTopic().token
        val status = client.status(token)
        assertEquals(AccountPlan.FREE to 5, status.plan to status.maxTopicCount)
        assertEquals(1 to false, status.topicCount to status.admin)
        val config = client.get("/v1/config").body<ServerPublicConfig>()
        assertNull(config.upgradeMonthlyUrl)
        assertEquals(HttpStatusCode.NotFound, client.post("/v1/stripe/webhook") { setBody("{}") }.status)
    }

    @Test
    fun `a paid invoice gives pro until its period ends and the grace after`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic().token
            val accountId = client.status(token).accountId
            assertEquals("https://buy.stripe.com/test_year", client.get("/v1/config").body<ServerPublicConfig>().upgradeYearlyUrl)
            assertEquals(AccountPlan.FREE to 2, client.status(token).let { it.plan to it.maxTopicCount })

            val end = clock.now + MONTH_MS
            client.stripe(clock, checkout("cs_1", accountId)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, end)).assertStatus(HttpStatusCode.NoContent)
            val pro = client.status(token)
            assertEquals(listOf(AccountPlan.PRO, 4, 5_000, 604_800), listOf(pro.plan, pro.maxTopicCount, pro.maxDailyMessageCount, pro.maxTtlSeconds))
            assertEquals(end to true, pro.planEndsAtMs to pro.renews)

            clock.now = end + Plans.GRACE_MS - 1
            assertEquals(AccountPlan.PRO, client.status(token).plan)
            clock.now = end + Plans.GRACE_MS
            assertEquals(AccountPlan.FREE, client.status(token).plan)
        }
    }

    @Test
    fun `an invoice before its checkout counts once the checkout names the account and each event counts once`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic().token
            val accountId = client.status(token).accountId
            val end = clock.now + YEAR_MS
            client.stripe(clock, invoice("in_1", clock.now, end)).assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.FREE, client.status(token).plan)
            client.stripe(clock, checkout("cs_1", accountId)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, checkout("cs_1", accountId)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, end)).assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.PRO to end, client.status(token).let { it.plan to it.planEndsAtMs })
        }
    }

    @Test
    fun `a checkout without the account id finds it by address and one no account matches waits for the admin`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic("Payer@Example.com").token
            client.stripe(clock, checkout("cs_1", null, email = "payer@example.com")).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, clock.now + MONTH_MS)).assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.PRO, client.status(token).plan)

            client.stripe(clock, checkout("cs_2", "acct-gone", email = "stranger@example.com", subscription = "sub_2"))
                .assertStatus(HttpStatusCode.NoContent)
            val admin = client.ownedTopic("admin@example.com").token
            assertEquals(listOf("cs_2"), client.adminList(admin).unmatchedPayments.map { it.id })
        }
    }

    @Test
    fun `a lapsed plan pauses every topic past the oldest the free plan takes on each way of sending`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val first = client.ownedTopic()
            val accountId = client.status(first.token).accountId
            client.stripe(clock, checkout("cs_1", accountId)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, clock.now + MONTH_MS)).assertStatus(HttpStatusCode.NoContent)
            clock.now += 1
            val second = client.registerAnother(first.token)
            clock.now += 1
            val third = client.registerAnother(first.token)
            clock.now += 1
            val hookKeys = WhspCrypto.generateTopicKeyPair()
            val hook = client.registerWebhook(first.token, hookKeys)
            assertEquals(HttpStatusCode.OK, client.post("/v1/hook/$hook") { setBody("as pro") }.status)

            client.stripe(clock, subscriptionDeleted(clock.now)).assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.FREE to false, client.status(first.token).let { it.plan to it.renews })
            val paused = client.topics(first.token).filter { it.second }.map { it.first }
            assertEquals(listOf(third.topicId, hookKeys.topicId), paused)

            assertEquals(HttpStatusCode.Accepted, client.send(second.topicId).status)
            val refused = client.send(third.topicId)
            refused.assertError(HttpStatusCode.Forbidden, "topic_disabled")
            assertEquals(2, refused.body<RelayError>().limit)
            client.post("/v1/hook/$hook") { setBody("as free") }.assertError(HttpStatusCode.Forbidden, "topic_disabled")
            // Nothing refused was stored, and the paused topic keeps what it had.
            assertEquals(1, client.get("/v1/topics/${hookKeys.topicId}/messages").body<List<RelayMessage>>().size)

            // Removing an active topic brings back the next oldest.
            assertEquals(HttpStatusCode.NoContent, client.delete("/v1/account/topics/${first.topicId}") { bearer(first.token) }.status)
            assertEquals(HttpStatusCode.Accepted, client.send(third.topicId).status)
            client.post("/v1/hook/$hook") { setBody("still paused") }.assertError(HttpStatusCode.Forbidden, "topic_disabled")

            // Pro again: every topic works.
            client.stripe(clock, checkout("cs_2", accountId, subscription = "sub_2")).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_2", clock.now, clock.now + MONTH_MS, subscription = "sub_2")).assertStatus(HttpStatusCode.NoContent)
            assertEquals(HttpStatusCode.OK, client.post("/v1/hook/$hook") { setBody("pro again") }.status)
            assertTrue(client.topics(first.token).none { it.second })
        }
    }

    @Test
    fun `a subscription set to end keeps pro to its end without renewing or grace`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic().token
            val accountId = client.status(token).accountId
            val end = clock.now + MONTH_MS
            client.stripe(clock, checkout("cs_1", accountId)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, end)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, subscriptionUpdated(cancelAtPeriodEnd = true)).assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.PRO to false, client.status(token).let { it.plan to it.renews })
            clock.now = end
            client.stripe(clock, subscriptionDeleted(end)).assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.FREE, client.status(token).plan)
        }
    }

    @Test
    fun `a whole refund takes back the payment it was for`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic().token
            val accountId = client.status(token).accountId
            val firstEnd = clock.now + MONTH_MS
            client.stripe(clock, checkout("cs_1", accountId)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, firstEnd)).assertStatus(HttpStatusCode.NoContent)
            clock.now = firstEnd
            client.stripe(clock, invoice("in_2", firstEnd, firstEnd + MONTH_MS)).assertStatus(HttpStatusCode.NoContent)

            client.stripe(clock, refund("ch_2")).assertStatus(HttpStatusCode.NoContent)
            assertEquals(firstEnd, client.status(token).planEndsAtMs)
            client.stripe(clock, refund("ch_2")).assertStatus(HttpStatusCode.NoContent)
            assertEquals(firstEnd, client.status(token).planEndsAtMs, "a refund counts once")
            client.stripe(clock, refund("ch_1")).assertStatus(HttpStatusCode.NoContent)
            assertEquals(null to AccountPlan.FREE, client.status(token).let { it.planEndsAtMs to it.plan })
        }
    }

    @Test
    fun `a refund of a first payment its checkout and invoice share ends pro`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic().token
            val accountId = client.status(token).accountId
            client.stripe(clock, checkout("cs_1", accountId, paymentIntent = "pi_1")).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, clock.now + MONTH_MS, paymentIntent = "pi_1"))
                .assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.PRO, client.status(token).plan)

            client.stripe(clock, refund("ch_1", paymentIntent = "pi_1")).assertStatus(HttpStatusCode.NoContent)
            assertEquals(null to AccountPlan.FREE, client.status(token).let { it.planEndsAtMs to it.plan })
        }
    }

    @Test
    fun `only what stripe signed within five minutes is taken`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val body = checkout("cs_1", "acct")
            client.post("/v1/stripe/webhook") { setBody(body) }.assertError(HttpStatusCode.Unauthorized, "invalid_signature")
            client.stripe(clock, body, secret = "whsec_other").assertError(HttpStatusCode.Unauthorized, "invalid_signature")
            client.stripe(clock, body, signedAtMs = clock.now - Payments.SIGNATURE_TOLERANCE_MS - 1_000)
                .assertError(HttpStatusCode.Unauthorized, "invalid_signature")
            client.stripe(clock, "not json").assertError(HttpStatusCode.BadRequest, "bad_request")
        }
        val now = 1_800_000_000_000L
        val signedAt = now / 1000
        val good = ServerCrypto.hmacSha256(SECRET.encodeToByteArray(), "$signedAt.{}".encodeToByteArray()).toHexString()
        assertTrue(stripeSignatureValid("{}".encodeToByteArray(), "t=$signedAt,v1=${"0".repeat(64)},v1=$good", SECRET, now), "any v1 may match")
        assertFalse(stripeSignatureValid("{ }".encodeToByteArray(), "t=$signedAt,v1=$good", SECRET, now))
    }

    @Test
    fun `only the admin reads every account with its message counts`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val busy = client.ownedTopic("busy@example.com")
            val admin = client.ownedTopic("Admin@Example.com").token
            client.get("/v1/admin/accounts") { bearer(busy.token) }.assertError(HttpStatusCode.NotFound, "not_found")
            assertTrue(client.status(admin).admin)

            client.stripe(clock, checkout("cs_1", client.status(busy.token).accountId)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, clock.now + YEAR_MS)).assertStatus(HttpStatusCode.NoContent)
            repeat(2) { assertEquals(HttpStatusCode.Accepted, client.send(busy.topicId).status) }
            clock.now += 10 * DAY_MS
            assertEquals(HttpStatusCode.Accepted, client.send(busy.topicId).status)
            clock.now += 3 * DAY_MS
            assertEquals(HttpStatusCode.Accepted, client.send(busy.topicId).status)

            val list = client.adminList(admin)
            val row = list.accounts.single { it.email == "busy@example.com" }
            assertEquals(listOf(1L, 2L, 4L), listOf(row.dayMessageCount, row.weekMessageCount, row.monthMessageCount))
            assertEquals(listOf(AccountPlan.PRO, Payments.INTERVAL_YEAR), listOf(row.plan, row.interval))
            assertEquals(1 to 0, row.topicCount to row.deviceCount)
            val totals = list.totals
            assertEquals(listOf(2, 1, 0, 1), listOf(totals.accountCount, totals.proAccountCount, totals.monthlyCount, totals.yearlyCount))
            assertEquals(listOf(2L, 1L, 4L), listOf(totals.topicCount, totals.dayMessageCount, totals.monthMessageCount))
        }
    }

    private suspend fun HttpClient.status(token: String): AccountStatus = get("/v1/account") { bearer(token) }.body()

    private suspend fun HttpClient.adminList(token: String): AdminAccountList = get("/v1/admin/accounts") { bearer(token) }.body()

    private suspend fun HttpClient.topics(token: String): List<Pair<String, Boolean>> =
        get("/v1/account/topics") { bearer(token) }.body<AccountTopicsResponse>().topics.map { it.topicId to it.disabled }

    private suspend fun HttpClient.send(topicId: String): HttpResponse = post("/v1/topics/$topicId") {
        json()
        setBody(PublishEnvelope(ciphertext = "sealed"))
    }

    private suspend fun HttpClient.registerWebhook(token: String, keys: dev.whsp.core.TopicKeyPair): String {
        val hook = WhspCrypto.newWebhookToken()
        val revision = get("/v1/account/vault") { bearer(token) }.body<EncryptedVaultRecord>().revision
        put("/v1/account/topics/${keys.topicId}") {
            bearer(token)
            json()
            setBody(TopicRegistration(TopicKind.WEBHOOK, keys.publicKey, hook, revision))
        }.assertStatus(HttpStatusCode.Created)
        return hook
    }

    /** Posts [body] to the webhook as Stripe does: signed with [secret] at [signedAtMs]. */
    private suspend fun HttpClient.stripe(clock: MutableClock, body: String, secret: String = SECRET, signedAtMs: Long = clock.now): HttpResponse {
        val t = signedAtMs / 1000
        val v1 = ServerCrypto.hmacSha256(secret.encodeToByteArray(), "$t.$body".encodeToByteArray()).toHexString()
        return post("/v1/stripe/webhook") {
            header("Stripe-Signature", "t=$t,v1=$v1")
            setBody(body)
        }
    }

    private suspend fun HttpResponse.assertStatus(status: HttpStatusCode) = assertEquals(status, this.status, body<String>())

    private fun event(type: String, data: String, createdMs: Long = 1_800_000_000_000L) =
        """{"id":"evt_${type.hashCode()}","type":"$type","created":${createdMs / 1000},"data":{"object":$data}}"""

    private fun checkout(id: String, accountId: String?, email: String = "owner@example.com", subscription: String = "sub_1", paymentIntent: String? = null) =
        event(
            "checkout.session.completed",
            """{"id":"$id","object":"checkout.session","payment_status":"paid","client_reference_id":${accountId.json()},""" +
                """"customer":"cus_1","subscription":"$subscription","customer_details":{"email":"$email"},"amount_total":300,"currency":"eur",""" +
                """"payment_intent":${paymentIntent.json()}}""",
        )

    private fun String?.json() = this?.let { "\"$it\"" } ?: "null"

    private fun invoice(id: String, startMs: Long, endMs: Long, subscription: String = "sub_1", paymentIntent: String? = null) = event(
        "invoice.paid",
        """{"id":"$id","object":"invoice","customer":"cus_1","amount_paid":300,"currency":"eur","billing_reason":"subscription_cycle",""" +
            """"payment_intent":${paymentIntent.json()},""" +
            """"parent":{"subscription_details":{"subscription":"$subscription"}},""" +
            """"lines":{"data":[{"period":{"start":${startMs / 1000},"end":${endMs / 1000}}}]}}""",
        startMs,
    )

    private fun subscriptionUpdated(cancelAtPeriodEnd: Boolean) = event(
        "customer.subscription.updated",
        """{"id":"sub_1","object":"subscription","status":"active","cancel_at_period_end":$cancelAtPeriodEnd}""",
    )

    private fun subscriptionDeleted(endedAtMs: Long) = event(
        "customer.subscription.deleted",
        """{"id":"sub_1","object":"subscription","status":"canceled","ended_at":${endedAtMs / 1000}}""",
        endedAtMs,
    )

    /** A whole refund of the customer's newest payment not refunded yet: subscription charges name no invoice. */
    private fun refund(chargeId: String, paymentIntent: String? = null) = event(
        "charge.refunded",
        """{"id":"$chargeId","object":"charge","customer":"cus_1","refunded":true,"payment_intent":${paymentIntent.json()}}""",
    )

    private companion object {
        const val SECRET = "whsec_test"
        const val DAY_MS = 86_400_000L
        const val MONTH_MS = 30 * DAY_MS
        const val YEAR_MS = 365 * DAY_MS
    }
}
