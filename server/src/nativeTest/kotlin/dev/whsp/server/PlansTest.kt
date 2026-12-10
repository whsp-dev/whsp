package dev.whsp.server

import dev.whsp.core.AccountPlan
import dev.whsp.core.AccountStatus
import dev.whsp.core.AccountTopicsResponse
import dev.whsp.core.AdminAccountList
import dev.whsp.core.DeleteAccountRequest
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayError
import dev.whsp.core.RelayMessage
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.TopicKind
import dev.whsp.core.TopicRegistration
import dev.whsp.core.WhspAccountCrypto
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
import kotlin.test.assertFailsWith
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
    fun `the admin and the listed addresses are pro without paying on a server that sells nothing`() {
        val config = ServerConfig(
            maxTopics = free.maxTopics,
            pro = PlanLimits(maxTopics = 4),
            adminEmail = "admin@example.com",
            proEmails = setOf("friend@example.com"),
        )
        withServer(config) { _, client ->
            val friend = client.status(client.ownedTopic("Friend@Example.com").token)
            assertEquals(listOf(AccountPlan.PRO, 4, true), listOf(friend.plan, friend.maxTopicCount, friend.planGranted))
            assertNull(friend.planEndsAtMs)
            val stranger = client.status(client.ownedTopic("stranger@example.com").token)
            assertEquals(listOf(AccountPlan.FREE, 2, false), listOf(stranger.plan, stranger.maxTopicCount, stranger.planGranted))
            val admin = client.ownedTopic("admin@example.com").token
            assertEquals(AccountPlan.PRO to true, client.status(admin).let { it.plan to it.planGranted })

            val list = client.adminList(admin)
            assertEquals(
                mapOf("friend@example.com" to true, "stranger@example.com" to false, "admin@example.com" to true),
                list.accounts.associate { it.email to it.planGranted },
            )
            assertEquals(2, list.totals.proAccountCount)
            assertNull(client.get("/v1/config").body<ServerPublicConfig>().upgradeMonthlyUrl)
        }
    }

    @Test
    fun `the pro addresses are read normalised and a word that is no address stops the server`() {
        assertEquals(setOf("ada@example.com", "bob@example.com"), ServerConfig.proEmails(" Ada@Example.com ,bob@example.com,, "))
        assertEquals(emptySet(), ServerConfig.proEmails(null))
        assertEquals(
            "WHSP_PRO_EMAILS: ada is not an email address",
            assertFailsWith<IllegalArgumentException> { ServerConfig.proEmails("ada") }.message,
        )
    }

    @Test
    fun `one payment link without the other stops the server`() {
        assertEquals(
            "WHSP_STRIPE_MONTHLY_LINK and WHSP_STRIPE_YEARLY_LINK go together: set both or neither",
            assertFailsWith<IllegalArgumentException> {
                ServerConfig(stripeWebhookSecret = "whsec_test", upgradeMonthlyUrl = "https://buy.stripe.com/test_month")
            }.message,
        )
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
    fun `an incomplete subscription in the same second as its activation never replaces it`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic().token
            client.stripe(clock, checkout("cs_1", client.status(token).accountId)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, clock.now + MONTH_MS)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, subscriptionUpdated(status = "active")).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, subscriptionUpdated(status = "incomplete")).assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.PRO to true, client.status(token).let { it.plan to it.renews })
        }
    }

    @Test
    fun `a whole refund takes back only the period it paid for`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic().token
            val accountId = client.status(token).accountId
            val start = clock.now
            client.stripe(clock, checkout("cs_1", accountId)).assertStatus(HttpStatusCode.NoContent)
            for (month in 0..2) {
                val from = start + month * MONTH_MS
                client.stripe(clock, invoice("in_$month", from, from + MONTH_MS)).assertStatus(HttpStatusCode.NoContent)
                // Since API 2025-03-31 an invoice doesn't name its payment intent: this event does.
                client.stripe(clock, invoicePayment("in_$month", "pi_$month")).assertStatus(HttpStatusCode.NoContent)
            }
            val paidTo = start + 3 * MONTH_MS

            // Refunding the oldest takes back none of the later months.
            client.stripe(clock, refund("ch_0", "pi_0")).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, refund("ch_0", "pi_0")).assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.PRO to paidTo, client.status(token).let { it.plan to it.planEndsAtMs })
            // Refunding the newest ends Pro where the one before it ends.
            client.stripe(clock, refund("ch_2", "pi_2")).assertStatus(HttpStatusCode.NoContent)
            assertEquals(start + 2 * MONTH_MS, client.status(token).planEndsAtMs)
            // A refund no payment here matches changes nothing: nothing is guessed.
            client.stripe(clock, refund("ch_9", "pi_unknown")).assertStatus(HttpStatusCode.NoContent)
            assertEquals(start + 2 * MONTH_MS, client.status(token).planEndsAtMs)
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
    fun `an unpaid subscription gets no grace and comes back once its invoice is paid`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic().token
            val accountId = client.status(token).accountId
            val end = clock.now + MONTH_MS
            client.stripe(clock, checkout("cs_1", accountId)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, end)).assertStatus(HttpStatusCode.NoContent)
            clock.now = end + 1
            client.stripe(clock, subscriptionUpdated(status = "unpaid", createdMs = clock.now)).assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.FREE to false, client.status(token).let { it.plan to it.renews })

            clock.now += DAY_MS
            client.stripe(clock, invoice("in_2", end, end + MONTH_MS)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, subscriptionUpdated(status = "active", createdMs = clock.now)).assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.PRO to true, client.status(token).let { it.plan to it.renews })
        }
    }

    @Test
    fun `a second subscription leaves the first one paying for its own periods`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic().token
            val accountId = client.status(token).accountId
            client.stripe(clock, checkout("cs_1", accountId)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, clock.now + MONTH_MS)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, checkout("cs_2", accountId, subscription = "sub_2")).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_2", clock.now, clock.now + MONTH_MS, subscription = "sub_2")).assertStatus(HttpStatusCode.NoContent)
            clock.now += DAY_MS
            client.stripe(clock, subscriptionDeleted(clock.now, id = "sub_2")).assertStatus(HttpStatusCode.NoContent)

            // The first one renews, and still counts.
            clock.now += MONTH_MS - DAY_MS
            val next = clock.now + MONTH_MS
            client.stripe(clock, invoice("in_3", clock.now, next)).assertStatus(HttpStatusCode.NoContent)
            assertEquals(Triple(AccountPlan.PRO, next, true), client.status(token).let { Triple(it.plan, it.planEndsAtMs, it.renews) })
            assertTrue(client.adminList(client.ownedTopic("admin@example.com").token).unmatchedPayments.isEmpty())
        }
    }

    @Test
    fun `a switch between yearly and monthly pays only for the new period`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic().token
            val accountId = client.status(token).accountId
            val start = clock.now
            client.stripe(clock, checkout("cs_1", accountId)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, clock.now + YEAR_MS)).assertStatus(HttpStatusCode.NoContent)
            // Yearly to monthly: a credit for the rest of the year, and the new month.
            clock.now += DAY_MS
            val monthEnd = clock.now + MONTH_MS
            val lines = listOf(Triple(-2_900L, clock.now, clock.now - DAY_MS + YEAR_MS), Triple(300L, clock.now, monthEnd))
            client.stripe(clock, invoice("in_2", clock.now, monthEnd, lines = lines)).assertStatus(HttpStatusCode.NoContent)
            // The credit is for time the first invoice already paid for: the new invoice pays for its month, not the year.
            assertEquals(start + YEAR_MS, client.status(token).planEndsAtMs)
            val admin = client.ownedTopic("admin@example.com").token
            assertEquals(Payments.INTERVAL_MONTH, client.adminList(admin).accounts.single { it.id == accountId }.interval)
        }
    }

    @Test
    fun `a subscription set to end before its checkout arrives stays set to end`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic().token
            val accountId = client.status(token).accountId
            client.stripe(clock, subscriptionUpdated(cancelAtPeriodEnd = true, createdMs = clock.now)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, clock.now + MONTH_MS)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, checkout("cs_1", accountId)).assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.PRO to false, client.status(token).let { it.plan to it.renews })
            // An older update delivered late changes nothing.
            client.stripe(clock, subscriptionUpdated(cancelAtPeriodEnd = false, createdMs = clock.now - 1)).assertStatus(HttpStatusCode.NoContent)
            assertFalse(client.status(token).renews)
        }
    }

    @Test
    fun `a deleted account's payments and the subscription still billing show to the admin as such`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val owned = client.ownedTopic("gone@example.com")
            val accountId = client.status(owned.token).accountId
            client.stripe(clock, checkout("cs_1", accountId)).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_1", clock.now, clock.now + MONTH_MS)).assertStatus(HttpStatusCode.NoContent)
            val keys = WhspAccountCrypto.deriveMasterKeys("gone@example.com", "correct horse battery", TEST_ITERATIONS)
            client.delete("/v1/account") {
                json()
                bearer(owned.token)
                setBody(DeleteAccountRequest(keys.authKey))
            }.assertStatus(HttpStatusCode.NoContent)
            clock.now += MONTH_MS
            client.stripe(clock, invoice("in_2", clock.now, clock.now + MONTH_MS)).assertStatus(HttpStatusCode.NoContent)

            val admin = client.ownedTopic("admin@example.com").token
            val list = client.adminList(admin)
            assertEquals(listOf("in_2" to true, "in_1" to true, "cs_1" to true), list.unmatchedPayments.map { it.id to it.accountDeleted })
            assertEquals(listOf("sub_1"), list.liveDeletedSubscriptions.map { it.id })
            // Once the admin cancels it in Stripe, it's no longer listed.
            client.stripe(clock, subscriptionDeleted(clock.now)).assertStatus(HttpStatusCode.NoContent)
            assertTrue(client.adminList(admin).liveDeletedSubscriptions.isEmpty())
        }
    }

    @Test
    fun `another product's checkout invoice and subscription on the same stripe account change nothing here`() {
        val clock = MutableClock()
        withServer(selling, clock) { _, client ->
            val token = client.ownedTopic("owner@example.com").token
            client.stripe(clock, checkout("cs_other", null, subscription = "sub_other", product = "wireway_pro")).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, subscriptionUpdated(id = "sub_other", product = "wireway_pro")).assertStatus(HttpStatusCode.NoContent)
            client.stripe(clock, invoice("in_other", clock.now, clock.now + YEAR_MS, subscription = "sub_other", product = "wireway_pro"))
                .assertStatus(HttpStatusCode.NoContent)
            assertEquals(AccountPlan.FREE, client.status(token).plan)

            val admin = client.adminList(client.ownedTopic("admin@example.com").token)
            assertEquals(emptyList(), admin.unmatchedPayments.map { it.id })
            assertEquals(emptyList(), admin.liveDeletedSubscriptions.map { it.id })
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
            assertEquals(listOf(2, 2, 0, 1), listOf(totals.accountCount, totals.proAccountCount, totals.monthlyCount, totals.yearlyCount))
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

    private fun checkout(
        id: String,
        accountId: String?,
        email: String = "owner@example.com",
        subscription: String = "sub_1",
        paymentIntent: String? = null,
        product: String = Payments.PRODUCT,
    ) = event(
        "checkout.session.completed",
        """{"id":"$id","object":"checkout.session","payment_status":"paid","client_reference_id":${accountId.json()},""" +
            """"metadata":{"product":"$product"},""" +
            """"customer":"cus_1","subscription":"$subscription","customer_details":{"email":"$email"},"amount_total":300,"currency":"eur",""" +
            """"payment_intent":${paymentIntent.json()}}""",
    )

    private fun String?.json() = this?.let { "\"$it\"" } ?: "null"

    /** A paid invoice of [subscription]; its [lines] are (amount, start, end), by default one line for the whole period. */
    private fun invoice(
        id: String,
        startMs: Long,
        endMs: Long,
        subscription: String = "sub_1",
        paymentIntent: String? = null,
        lines: List<Triple<Long, Long, Long>> = listOf(Triple(300L, startMs, endMs)),
        product: String = Payments.PRODUCT,
    ) = event(
        "invoice.paid",
        """{"id":"$id","object":"invoice","customer":"cus_1","amount_paid":300,"currency":"eur","billing_reason":"subscription_cycle",""" +
            """"payment_intent":${paymentIntent.json()},""" +
            """"parent":{"subscription_details":{"subscription":"$subscription","metadata":{"product":"$product"}}},""" +
            """"lines":{"data":[""" +
            lines.joinToString(",") { (amount, from, to) -> """{"amount":$amount,"period":{"start":${from / 1000},"end":${to / 1000}}}""" } +
            """]}}""",
        startMs,
    )

    /** Which invoice a payment intent paid: API 2025-03-31 and later. */
    private fun invoicePayment(invoiceId: String, paymentIntent: String) = event(
        "invoice_payment.paid",
        """{"id":"inpay_$invoiceId","object":"invoice_payment","invoice":"$invoiceId","status":"paid",""" +
            """"payment":{"type":"payment_intent","payment_intent":"$paymentIntent"}}""",
    )

    private fun subscriptionUpdated(
        cancelAtPeriodEnd: Boolean = false,
        status: String = "active",
        createdMs: Long = 1_800_000_000_000L,
        id: String = "sub_1",
        product: String = Payments.PRODUCT,
    ) = event(
        "customer.subscription.updated",
        """{"id":"$id","object":"subscription","customer":"cus_1","status":"$status","cancel_at_period_end":$cancelAtPeriodEnd,""" +
            """"metadata":{"product":"$product"}}""",
        createdMs,
    )

    private fun subscriptionDeleted(endedAtMs: Long, id: String = "sub_1") = event(
        "customer.subscription.deleted",
        """{"id":"$id","object":"subscription","customer":"cus_1","status":"canceled","ended_at":${endedAtMs / 1000},""" +
            """"metadata":{"product":"${Payments.PRODUCT}"}}""",
        endedAtMs,
    )

    /** A whole refund of the charge that [paymentIntent] made. */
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
