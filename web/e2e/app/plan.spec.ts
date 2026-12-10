import { createHmac, randomUUID } from 'node:crypto';
import type { APIRequestContext, Page } from '@playwright/test';
import { m } from '../../src/lib/paraglide/messages';
import { STRIPE_WEBHOOK_SECRET } from '../ports';
import { addTopic, checkA11y, expect, signUp, submitUnlock, test, topic, unlock } from './fixtures';

// Paid plans against the real whsp-server, which sells Pro here (e2e/whsp-server.ts): the account page's payment links, Stripe's
// webhook making an account Pro and ending it, the topics past Free's 5 paused, and the wait after paying.

/** Posts [event] to the server's Stripe webhook, signed as Stripe signs it (docs/PROTOCOL.md §6, Plans). */
async function stripe(request: APIRequestContext, type: string, object: Record<string, unknown>): Promise<void> {
	const t = Math.floor(Date.now() / 1000);
	const body = JSON.stringify({ id: `evt_${randomUUID()}`, type, created: t, data: { object } });
	const v1 = createHmac('sha256', STRIPE_WEBHOOK_SECRET)
		.update(`${String(t)}.${body}`)
		.digest('hex');
	const answer = await request.post('/v1/stripe/webhook', {
		headers: { 'content-type': 'application/json', 'stripe-signature': `t=${String(t)},v1=${v1}` },
		data: body
	});
	expect(answer.status(), type).toBe(204);
}

/** A subscription Stripe sold to [accountId]: its checkout, its first month's invoice paid, and it renewing. */
async function buyPro(
	request: APIRequestContext,
	accountId: string
): Promise<{ subscription: string; customer: string }> {
	const subscription = `sub_${randomUUID()}`;
	const customer = `cus_${randomUUID()}`;
	const now = Math.floor(Date.now() / 1000);
	await stripe(request, 'checkout.session.completed', {
		id: `cs_${randomUUID()}`,
		payment_status: 'paid',
		client_reference_id: accountId,
		customer,
		subscription,
		amount_total: 300,
		currency: 'eur'
	});
	await stripe(request, 'invoice.paid', {
		id: `in_${randomUUID()}`,
		customer,
		amount_paid: 300,
		currency: 'eur',
		parent: { subscription_details: { subscription } },
		lines: { data: [{ amount: 300, period: { start: now, end: now + 30 * 24 * 3600 } }] }
	});
	await stripe(request, 'customer.subscription.created', { id: subscription, customer, status: 'active' });
	return { subscription, customer };
}

async function openAccount(page: Page): Promise<void> {
	await page
		.getByRole('banner')
		.getByRole('link', { name: new RegExp(`^${m.app_account_link()}`) })
		.click();
	await expect(page.getByRole('heading', { level: 1, name: m.account_title() })).toBeVisible();
}

/** The account's id, as the yearly payment link carries it. */
async function accountIdOf(page: Page): Promise<string> {
	const href = await page.getByTestId('buy-yearly').getAttribute('href');
	const id = new URL(href ?? '').searchParams.get('client_reference_id');
	expect(id).toBeTruthy();
	return id ?? '';
}

test('the plan panel offers pro with the account on each payment link', async ({ page }) => {
	const { email } = await signUp(page);
	await openAccount(page);
	await expect(page.getByTestId('plan-status')).toHaveText('You’re on Free.');
	for (const [id, link] of [
		['buy-yearly', 'https://buy.stripe.com/test_yearly'],
		['buy-monthly', 'https://buy.stripe.com/test_monthly']
	] as const) {
		const url = new URL((await page.getByTestId(id).getAttribute('href')) ?? '');
		expect(url.origin + url.pathname).toBe(link);
		expect(url.searchParams.get('client_reference_id')).toMatch(/.+/);
		expect(url.searchParams.get('prefilled_email')).toBe(email);
	}
	await checkA11y(page, 'plan panel');
});

test('a pro that ends pauses the topics past free until one is deleted', async ({ page, request }) => {
	await signUp(page);
	await openAccount(page);
	const { subscription, customer } = await buyPro(request, await accountIdOf(page));
	// Each topic added asks for the plan again: the panel says Pro by the time the topics are in.
	const names = ['one', 'two', 'three', 'four', 'five', 'six'];
	for (const name of names) await addTopic(page, name);
	await openAccount(page);
	await expect(page.getByTestId('plan-status')).toContainText('Pro');
	// Deleting the account wouldn't stop Stripe billing.
	await expect(page.getByTestId('delete-subscription-warning')).toBeVisible();

	await stripe(request, 'customer.subscription.deleted', {
		id: subscription,
		customer,
		status: 'canceled',
		ended_at: Math.floor(Date.now() / 1000) - 1
	});
	// Unlocking asks for the plan.
	await page.reload();
	await unlock(page);
	const six = topic(page, 'six');
	await expect(six).toHaveAttribute('data-paused', 'true');
	await expect(six.getByTestId('topic-paused')).toHaveText(m.topic_paused({ max: 5 }));
	await expect(topic(page, 'five')).toHaveAttribute('data-paused', 'false');
	await checkA11y(page, 'paused topic');

	// Deleting an active topic brings back the next oldest, once the server has unregistered it.
	await topic(page, 'one').getByRole('button', { name: 'Delete one' }).click();
	await page.getByRole('alertdialog').getByRole('button', { name: 'Delete topic' }).click();
	await expect(topic(page, 'one')).toHaveCount(0);
	await expect(six).toHaveAttribute('data-paused', 'false');
	await expect(six.getByTestId('topic-paused')).toHaveCount(0);

	await openAccount(page);
	await expect(page.getByTestId('plan-status')).toHaveText('You’re on Free.');
	await expect(page.getByTestId('plan-paused')).toHaveCount(0);
});

test('coming back from stripe waits for the payment then welcomes pro and drops the parameter', async ({
	page,
	request
}) => {
	await signUp(page);
	await openAccount(page);
	const accountId = await accountIdOf(page);

	// A page load from Stripe's redirect: the vault locks, and unlocking comes back here.
	await page.goto('/app/account?upgraded=1');
	await submitUnlock(page);
	await expect(page.getByText(m.account_plan_waiting())).toBeVisible();
	await expect(page).toHaveURL(/\/app\/account$/);

	await buyPro(request, accountId);
	await expect(page.getByText(m.account_plan_welcome())).toBeVisible({ timeout: 10_000 });
	await expect(page.getByTestId('plan-status')).toContainText('Pro');
});
