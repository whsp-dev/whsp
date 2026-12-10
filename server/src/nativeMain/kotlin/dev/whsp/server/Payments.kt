package dev.whsp.server

import co.touchlab.kermit.Logger
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlin.math.abs

private val log = Logger.withTag("payments")

/**
 * Whether [header] (`t=...,v1=...`) signs [body] with [secret], within [Payments.SIGNATURE_TOLERANCE_MS] of [nowMs]. Any `v1` may
 * match: rolling the secret sends two.
 */
internal fun stripeSignatureValid(body: ByteArray, header: String, secret: String, nowMs: Long): Boolean {
    val parts = header.split(',').map { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }
    val signedAt = parts.firstOrNull { it.first == "t" }?.second?.toLongOrNull() ?: return false
    if (abs(nowMs - signedAt * MS_PER_SECOND) > Payments.SIGNATURE_TOLERANCE_MS) return false
    val expected = ServerCrypto.hmacSha256(secret.encodeToByteArray(), "$signedAt.".encodeToByteArray() + body).toHexString().encodeToByteArray()
    return parts.filter { it.first == "v1" }.fold(false) { matched, part ->
        ServerCrypto.constantTimeEquals(part.second.encodeToByteArray(), expected) || matched
    }
}

/**
 * Selling Pro through Stripe (docs/PROTOCOL.md §6, Plans; docs/payments.md): `POST /v1/stripe/webhook`, signed with the endpoint's
 * secret. The server holds no Stripe API key and never a card: everything it knows came in these events.
 *
 * - A paid Checkout Session ties its customer and subscription to the account the web app named (`client_reference_id`), or failing
 *   that the account with the address given at checkout; a payment no account matches is kept for the admin.
 * - A paid invoice moves the account's `plan_until_ms` to the end of the period it paid for, a month or a year alike. Stripe doesn't
 *   promise the order: an invoice that comes before its checkout waits for it.
 * - A subscription set to end with its period won't renew; one that ended takes away the grace, and ends Pro then if that's sooner.
 * - A whole refund puts the account back where it was before that payment (a first payment's: Pro ends now). Stripe keeps the
 *   subscription running, so it's cancelled by hand in Stripe.
 *
 * Stripe sends an event more than once and retries for three days until it gets a 2xx, so each payment counts once (the `payment` row's id
 * and its refund's charge).
 */
class Payments(private val database: WhspDatabase, private val webhookSecret: String, private val clock: Clock = Clock.System) {
    private val q get() = database.q

    /** One delivery: `401 invalid_signature` unless Stripe signed exactly these bytes, then whatever its type calls for. */
    fun handleWebhook(body: ByteArray, signature: String?) {
        if (signature == null || !stripeSignatureValid(body, signature, webhookSecret, clock.nowMs())) {
            unauthorized("invalid_signature", "That isn't signed by Stripe")
        }
        val event = parseEvent(body)
        val createdAtMs = event.long("created")?.times(MS_PER_SECOND) ?: unreadable()
        val thing = event.obj("data")?.obj("object") ?: unreadable()
        when (event.text("type")) {
            "checkout.session.completed", "checkout.session.async_payment_succeeded" -> checkoutPaid(thing, createdAtMs)
            "invoice.paid" -> invoicePaid(thing, createdAtMs)
            "customer.subscription.updated" -> subscriptionUpdated(thing, createdAtMs)
            "customer.subscription.deleted" -> subscriptionEnded(thing, createdAtMs)
            "charge.refunded" -> chargeRefunded(thing)
        }
    }

    private fun checkoutPaid(session: JsonObject, paidAt: Long) {
        if (session.text("payment_status") !in PAID_STATUSES) return
        val id = session.text("id") ?: unreadable()
        val customer = session.text("customer")
        val subscription = session.text("subscription")
        database.db.transaction {
            if (q.paymentById(id).executeAsOneOrNull() != null) return@transaction
            val accountId = session.text("client_reference_id")?.takeIf { q.accountById(it).executeAsOneOrNull() != null }
                ?: (session.obj("customer_details")?.text("email") ?: session.text("customer_email"))
                    ?.let { q.accountIdByEmail(it.trim().lowercase()).executeAsOneOrNull() }
            q.insertPayment(
                id, accountId, KIND_CHECKOUT, customer, subscription, session.text("payment_intent"), null,
                session.long("amount_total"), session.text("currency"), paidAt, null, null,
            )
            if (accountId == null) {
                log.e { "Checkout $id matches no account: it's in the admin's unmatched payments" }
                return@transaction
            }
            q.setStripeIds(customer, subscription, accountId)
            subscription?.let { applyWaitingInvoices(it, accountId) }
            log.i { "Checkout $id is account $accountId's" }
        }
    }

    /** Invoices of [subscription] that came before its checkout: now [accountId]'s. */
    private fun applyWaitingInvoices(subscription: String, accountId: String) {
        q.unmatchedInvoicesForSubscription(subscription).executeAsList().sortedBy { it.paid_at_ms }.forEach { invoice ->
            val previous = q.accountPlan(accountId).executeAsOne().plan_until_ms
            q.matchPayment(accountId, previous, invoice.id)
            invoice.period_end_ms?.let { q.setPlanUntil(maxOf(previous ?: 0L, it), accountId) }
        }
    }

    private fun invoicePaid(invoice: JsonObject, paidAt: Long) {
        val id = invoice.text("id") ?: unreadable()
        // Since API version 2025-03-31 it is under parent; before that, on the invoice itself.
        val subscription = invoice.obj("parent")?.obj("subscription_details")?.text("subscription") ?: invoice.text("subscription") ?: return
        val periods = (invoice.obj("lines")?.get("data") as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.obj("period") }
        val periodEnd = periods.mapNotNull { it.long("end") }.maxOrNull()?.times(MS_PER_SECOND) ?: unreadable()
        val periodStart = periods.mapNotNull { it.long("start") }.minOrNull()?.times(MS_PER_SECOND)
        // A year's period is over 300 days, a month's at most 31: Stripe's line names its price only by id in newer API versions.
        val interval = periodStart?.let { if (periodEnd - it > YEAR_THRESHOLD_MS) INTERVAL_YEAR else INTERVAL_MONTH }
        database.db.transaction {
            if (q.paymentById(id).executeAsOneOrNull() != null) return@transaction
            val account = q.accountBySubscription(subscription).executeAsOneOrNull()
            q.insertPayment(
                id, account?.id, KIND_INVOICE, invoice.text("customer"), subscription, invoice.text("payment_intent"), interval,
                invoice.long("amount_paid"), invoice.text("currency"), paidAt, periodEnd, account?.plan_until_ms,
            )
            if (account == null) {
                log.i { "Invoice $id waits for its checkout" }
                return@transaction
            }
            q.setPlanUntil(maxOf(account.plan_until_ms ?: 0L, periodEnd), account.id)
            log.i { "Invoice $id paid account ${account.id}'s plan" }
        }
    }

    private fun subscriptionUpdated(subscription: JsonObject, at: Long) {
        val id = subscription.text("id") ?: unreadable()
        if (subscription.text("status") in ENDED_STATUSES) return subscriptionEnded(subscription, at)
        val cancelling = (subscription["cancel_at_period_end"] as? JsonPrimitive)?.booleanOrNull == true || subscription.long("cancel_at") != null
        q.setPlanCancelled(if (cancelling) 1L else 0L, id)
    }

    private fun subscriptionEnded(subscription: JsonObject, at: Long) {
        val id = subscription.text("id") ?: unreadable()
        val endedAt = subscription.long("ended_at")?.times(MS_PER_SECOND) ?: at
        q.endSubscription(endedAt = endedAt, subscriptionId = id)
        log.i { "Subscription $id ended" }
    }

    /**
     * Only a whole refund, and once per charge. Found by its payment intent when it has one, else as the customer's newest invoice not
     * refunded yet; the account goes back to what it had before that payment.
     */
    private fun chargeRefunded(charge: JsonObject) {
        if ((charge["refunded"] as? JsonPrimitive)?.booleanOrNull != true) return
        val chargeId = charge.text("id") ?: unreadable()
        database.db.transaction {
            if (q.paymentByRefundCharge(chargeId).executeAsOneOrNull() != null) return@transaction
            val payment = charge.text("payment_intent")?.let { q.paymentByPaymentIntent(it).executeAsOneOrNull() }
                ?: charge.text("customer")?.let { q.newestUnrefundedForCustomer(it).executeAsOneOrNull() }
            if (payment == null) {
                log.w { "Charge $chargeId was refunded, and no payment here is for it" }
                return@transaction
            }
            q.setRefunded(clock.nowMs(), chargeId, payment.id)
            val accountId = payment.account_id ?: return@transaction
            if (payment.kind == KIND_INVOICE) q.setPlanUntil(payment.previous_until_ms, accountId)
            log.w { "Charge $chargeId refunded payment ${payment.id}: account $accountId's plan goes back. Cancel the subscription in Stripe" }
        }
    }

    private fun parseEvent(body: ByteArray): JsonObject = try {
        whspJson.parseToJsonElement(body.decodeToString()).jsonObject
    } catch (_: SerializationException) {
        unreadable()
    } catch (_: IllegalArgumentException) {
        unreadable()
    }

    private fun unreadable(): Nothing = badRequest("bad_request", "That isn't the Stripe event this call expects")

    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.long(name: String): Long? = (this[name] as? JsonPrimitive)?.longOrNull

    private fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject

    companion object {
        /** How far a signature's time may be from our clock: Stripe's own libraries' default. Stripe signs each retry anew. */
        const val SIGNATURE_TOLERANCE_MS = 5 * 60_000L

        const val KIND_CHECKOUT = "checkout"
        const val KIND_INVOICE = "invoice"
        const val INTERVAL_MONTH = "month"
        const val INTERVAL_YEAR = "year"

        private const val YEAR_THRESHOLD_MS = 300 * 86_400_000L

        /** `no_payment_required` is a session paid in full by a coupon. */
        private val PAID_STATUSES = setOf("paid", "no_payment_required")
        private val ENDED_STATUSES = setOf("canceled", "unpaid", "incomplete_expired")
    }
}

private const val MS_PER_SECOND = 1_000L
