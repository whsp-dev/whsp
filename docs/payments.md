# Selling Pro through Stripe

How whsp.dev sells Pro: what to set up in Stripe, what to set on the host, and how to check it. The wire side (the webhook, the
events, what the server keeps) is `docs/PROTOCOL.md` §6, Plans; this is the operator's side.

## The shape of it

- Pro is sold on the web only: the account page of the web app (`/app/account`) opens one of two Stripe payment links, by the
  month (€3) or by the year (€30). The apps never sell anything; they show the plan the account has and pause topics past its cap.
- Stripe is the merchant of record (Managed Payments): it takes the card, charges the tax, sends the receipts and invoices, and
  is where a customer changes or cancels the subscription (link.com, with the address they paid with). There is no cancel button
  of ours.
- The server holds no Stripe API key. It learns of payments only from Stripe's signed webhook, and ties them to the account named
  by the link's `client_reference_id` (the web adds it, with `prefilled_email`). A checkout without one falls back to the
  customer's address; a payment neither matches shows on `/app/admin` as unmatched, to refund by hand.

## In Stripe

1. A product, **whsp Pro**, with two recurring prices: €3 a month and €30 a year, tax behaviour as Managed Payments asks.
2. Two payment links, one per price:
   - After payment, redirect to `https://whsp.dev/app/account?upgraded=1` (the page waits for the webhook and says when Pro is on).
   - One subscription per customer; collect the address; don't ask for anything else.
   - Metadata `product` = `whsp_pro` on the link and on its subscriptions: `stripe payment_links create ... -d
     "metadata[product]=whsp_pro" -d "subscription_data[metadata][product]=whsp_pro"`.
     The server takes only what carries it, since the account also sells Wireway and every endpoint gets every event. Wireway's
     own webhook in turn ignores what carries it.
3. A webhook endpoint at `https://whsp.dev/v1/stripe/webhook`, on the account's current API version, with these events:
   - `checkout.session.completed`, `checkout.session.async_payment_succeeded`
   - `invoice.paid`, `invoice_payment.paid` (which invoice a payment paid: a refund names only the payment)
   - `customer.subscription.created`, `customer.subscription.updated`, `customer.subscription.deleted`
   - `charge.refunded`
4. The endpoint's signing secret (`whsec_…`) goes on the host, below.

## On the host

In `/etc/whsp.env` (`deploy/whsp.env.example` has the lines), then `sudo systemctl restart whsp`:

```sh
WHSP_STRIPE_WEBHOOK_SECRET=whsec_...
WHSP_STRIPE_MONTHLY_LINK=https://buy.stripe.com/...
WHSP_STRIPE_YEARLY_LINK=https://buy.stripe.com/...
WHSP_ADMIN_EMAIL=admin@example.com
```

Pro's caps default to what whsp.dev sells (100 topics, 5,000 messages a day, 7 days, 20 devices); `WHSP_PRO_*` changes them, and
`web/src/lib/site/plans.ts` must then say the same.

## Checking it

- In test mode first: the same steps with test prices, links and endpoint secret, then a payment with Stripe's test card. The
  account page should show Pro within seconds, and `/app/admin` the account as Pro, monthly or yearly, with its due date.
- Against a server on this machine, `stripe listen --forward-to localhost:8080/v1/stripe/webhook` prints a `whsec_` secret for
  `WHSP_STRIPE_WEBHOOK_SECRET` and forwards test mode's events. Pay through the sandbox's tagged links: `stripe trigger`'s events
  carry no `product` metadata, so the server answers them `204` and changes nothing.
- Stripe's dashboard shows each webhook delivery and the server's answer: `204` taken, `401 invalid_signature` a wrong secret
  (or a clock more than 5 minutes off), `400` an event the server couldn't read. A failed delivery is retried by Stripe.
- A whole refund in Stripe takes back the period that payment paid for, and only that one; Stripe goes on billing, so cancel the
  subscription too if it should stop. Cancelling keeps Pro to the end of the period. When Pro ends the account's five oldest
  topics keep taking messages and the rest are paused (`403 topic_disabled`), never deleted.
- A customer who pays twice has two subscriptions, both billing: the server logs it, and `/app/admin`'s account shows the later
  period. Cancel and refund one in Stripe.
- Deleting an account keeps its payments, listed on `/app/admin` as the deleted account's, and a subscription still billing for
  it under its own heading: the server can't cancel it, so cancel it in Stripe (and refund if fair). It leaves the list once
  Stripe says it ended.
