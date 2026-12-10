import type { AccountStatus } from '$lib/api/client';

/**
 * [link], a Stripe payment link, for [account]: `client_reference_id` names the account, which the server's webhook ties the payment
 * to, and `prefilled_email` saves typing the address (docs/PROTOCOL.md §6, Plans). Neither is a secret: the account id is in every
 * sign-in, and Stripe learns the address at checkout anyway.
 */
export function checkoutUrl(link: string, account: Pick<AccountStatus, 'account_id' | 'email'>): string {
	const url = new URL(link);
	url.searchParams.set('client_reference_id', account.account_id);
	url.searchParams.set('prefilled_email', account.email);
	return url.toString();
}

/** How often, and for how long, the account page asks for the plan after coming back from Stripe. */
export const CONFIRM_EVERY_MS = 3_000;
export const CONFIRM_FOR_MS = 30_000;
