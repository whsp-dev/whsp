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
 * - The Stripe account may sell other products, and every endpoint gets every event, so a checkout, invoice or subscription counts
 *   only when it carries `product` = [PRODUCT] in its metadata (the payment links set it on the session and on the subscription,
 *   which its invoices copy). Anything else is left alone.
 * - A paid Checkout Session ties its customer and subscription to the account the web app named (`client_reference_id`), or failing
 *   that the account with the address given at checkout; a payment no account matches is kept for the admin.
 * - A paid invoice pays for its period, a month or a year alike: the account is Pro until the latest period an invoice of its
 *   subscriptions paid for and no refund took back ([Plans]). Stripe doesn't promise the order: an invoice or a subscription's
 *   update that comes before its checkout waits for it.
 * - A subscription set to end with its period won't renew; one that ended takes away the grace, and ends Pro then if that's sooner.
 *   An account may have several (bought twice): each pays for its own periods.
 * - A whole refund takes back the one payment it refunds (a first payment's: Pro ends now). Stripe keeps the subscription running,
 *   so it's cancelled by hand in Stripe.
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
            "invoice_payment.paid" -> invoicePaymentPaid(thing)
            "customer.subscription.created", "customer.subscription.updated", "customer.subscription.deleted" ->
                subscriptionChanged(thing, createdAtMs)
            "charge.refunded" -> chargeRefunded(thing)
        }
    }

    private fun checkoutPaid(session: JsonObject, paidAt: Long) {
        if (session.text("payment_status") !in PAID_STATUSES || !session.isOurs()) return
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
                session.long("amount_total"), session.text("currency"), paidAt, null, 0L,
            )
            if (accountId == null) {
                log.e { "Checkout $id matches no account: it's in the admin's unmatched payments" }
                return@transaction
            }
            if (subscription != null) {
                if (q.planSubscriptions(accountId).executeAsList().any { it.ended_at_ms == null && it.id != subscription }) {
                    log.w { "Checkout $id gives account $accountId a second subscription: both bill until one is cancelled in Stripe" }
                }
                if (q.subscriptionById(subscription).executeAsOneOrNull() == null) {
                    // What it says of the subscription waits for its own events, older or newer than this.
                    q.insertSubscription(subscription, accountId, customer, null, 0L, null, 0L)
                } else {
                    q.claimSubscription(accountId = accountId, customerId = customer, id = subscription)
                }
                q.matchSubscriptionPayments(accountId, subscription)
            }
            log.i { "Checkout $id is account $accountId's" }
        }
    }

    /**
     * A paid invoice: the period it paid for is its lines' (a month or a year alike), leaving out credits for time unused (a negative
     * line, as when switching between monthly and yearly), which cover time already paid for.
     */
    private fun invoicePaid(invoice: JsonObject, paidAt: Long) {
        val id = invoice.text("id") ?: unreadable()
        // Since API version 2025-03-31 it is under parent; before that, on the invoice itself.
        val details = invoice.obj("parent")?.obj("subscription_details") ?: invoice.obj("subscription_details")
        if (details?.isOurs() != true) return
        val subscription = details.text("subscription") ?: invoice.text("subscription") ?: return
        val periods = (invoice.obj("lines")?.get("data") as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
            .filter { (it.long("amount") ?: 0L) >= 0L }
            .mapNotNull { it.obj("period") }
        val periodEnd = periods.mapNotNull { it.long("end") }.maxOrNull()?.times(MS_PER_SECOND)
        val periodStart = periods.mapNotNull { it.long("start") }.minOrNull()?.times(MS_PER_SECOND)
        // A year's period is over 300 days, a month's at most 31: Stripe's line names its price only by id in newer API versions.
        val interval = if (periodStart == null ||
            periodEnd == null
        ) {
            null
        } else if (periodEnd - periodStart > YEAR_THRESHOLD_MS) {
            INTERVAL_YEAR
        } else {
            INTERVAL_MONTH
        }
        database.db.transaction {
            if (q.paymentById(id).executeAsOneOrNull() != null) return@transaction
            val owner = q.subscriptionById(subscription).executeAsOneOrNull()
            q.insertPayment(
                id, owner?.account_id, KIND_INVOICE, invoice.text("customer"), subscription, invoice.text("payment_intent"), interval,
                invoice.long("amount_paid"), invoice.text("currency"), paidAt, periodEnd, owner?.account_deleted ?: 0L,
            )
            when {
                owner?.account_id != null -> log.i { "Invoice $id paid account ${owner.account_id}'s plan" }
                owner?.account_deleted == 1L -> log.e { "Invoice $id is for a deleted account's subscription $subscription: cancel it in Stripe" }
                else -> log.i { "Invoice $id waits for its checkout" }
            }
        }
    }

    /**
     * Which invoice a payment intent paid (API 2025-03-31 and later), so a refund, which names only the intent, finds it. An
     * `invoice_payment` carries no metadata and may come before its invoice, so every one is kept, other products' too: a pair of
     * ids no payment here matches changes nothing.
     */
    private fun invoicePaymentPaid(invoicePayment: JsonObject) {
        val invoice = invoicePayment.text("invoice") ?: return
        val intent = invoicePayment.obj("payment")?.text("payment_intent") ?: return
        q.insertInvoiceIntent(intent, invoice)
    }

    /**
     * A subscription created, changed or ended: its status, whether it's set to end with its period, and when it ended. Only the
     * newest event counts, so one delivered late changes nothing; one before its checkout is kept until the checkout names the account.
     * Stripe's times are whole seconds, so of two in the same second an `incomplete` status (a card still being confirmed) never
     * replaces another: it comes first.
     */
    private fun subscriptionChanged(subscription: JsonObject, at: Long) {
        if (!subscription.isOurs()) return
        val id = subscription.text("id") ?: unreadable()
        val status = subscription.text("status")
        val cancelling = (subscription["cancel_at_period_end"] as? JsonPrimitive)?.booleanOrNull == true || subscription.long("cancel_at") != null
        val endedAt = if (status in ENDED_STATUSES) subscription.long("ended_at")?.times(MS_PER_SECOND) ?: at else null
        val customer = subscription.text("customer")
        database.db.transaction {
            val known = q.subscriptionById(id).executeAsOneOrNull()
            when {
                known == null -> q.insertSubscription(id, null, customer, status, if (cancelling) 1L else 0L, endedAt, at)
                known.updated_at_ms > at -> return@transaction
                known.updated_at_ms == at && status in EARLY_STATUSES && known.status !in EARLY_STATUSES -> return@transaction
                else -> q.updateSubscription(status, if (cancelling) 1L else 0L, endedAt, at, customer, id)
            }
            log.i { "Subscription $id is $status" }
        }
    }

    /**
     * Only a whole refund, and once per charge: the payment it paid is found by its payment intent (through the invoice it paid,
     * since API 2025-03-31), and no longer counts, so the account is Pro until its latest payment not refunded. One no payment here
     * matches is left to the admin: nothing is guessed. Stripe keeps the subscription running, so it's cancelled by hand in Stripe.
     */
    private fun chargeRefunded(charge: JsonObject) {
        if ((charge["refunded"] as? JsonPrimitive)?.booleanOrNull != true) return
        val chargeId = charge.text("id") ?: unreadable()
        val intent = charge.text("payment_intent")
        database.db.transaction {
            if (q.paymentByRefundCharge(chargeId).executeAsOneOrNull() != null) return@transaction
            val payment = intent?.let {
                q.invoiceForIntent(it).executeAsOneOrNull()?.let { invoice -> q.paymentById(invoice).executeAsOneOrNull() }
                    ?: q.paymentByPaymentIntent(it).executeAsOneOrNull()
            }
            if (payment == null) {
                log.w { "Charge $chargeId was refunded, and no payment here is for it" }
                return@transaction
            }
            q.setRefunded(clock.nowMs(), chargeId, payment.id)
            log.w { "Charge $chargeId refunded payment ${payment.id}: cancel its subscription in Stripe if it should stop" }
        }
    }

    private fun parseEvent(body: ByteArray): JsonObject = try {
        whspJson.parseToJsonElement(body.decodeToString()).jsonObject
    } catch (_: SerializationException) {
        unreadable()
    } catch (_: IllegalArgumentException) {
        unreadable()
    }

    /** Whether this checkout, subscription or invoice's subscription details are whsp Pro's, not another product's on the account. */
    private fun JsonObject.isOurs(): Boolean = obj("metadata")?.text("product") == PRODUCT

    private fun unreadable(): Nothing = badRequest("bad_request", "That isn't the Stripe event this call expects")

    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.long(name: String): Long? = (this[name] as? JsonPrimitive)?.longOrNull

    private fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject

    companion object {
        /** How far a signature's time may be from our clock: Stripe's own libraries' default. Stripe signs each retry anew. */
        const val SIGNATURE_TOLERANCE_MS = 5 * 60_000L

        /** The `product` metadata whsp Pro's payment links put on their checkouts and subscriptions (docs/payments.md). */
        const val PRODUCT = "whsp_pro"

        const val KIND_CHECKOUT = "checkout"
        const val KIND_INVOICE = "invoice"
        const val INTERVAL_MONTH = "month"
        const val INTERVAL_YEAR = "year"

        private const val YEAR_THRESHOLD_MS = 300 * 86_400_000L

        /** `no_payment_required` is a session paid in full by a coupon. */
        private val PAID_STATUSES = setOf("paid", "no_payment_required")
        private val ENDED_STATUSES = setOf("canceled", "incomplete_expired")

        /** A subscription's statuses before its first payment went through: never newer than another in the same second. */
        private val EARLY_STATUSES = setOf(null, "incomplete")
    }
}

private const val MS_PER_SECOND = 1_000L
