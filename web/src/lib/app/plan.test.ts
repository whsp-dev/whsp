import { describe, expect, it } from 'vitest';
import { checkoutUrl } from './plan';

describe('checkoutUrl', () => {
	it('names the account and fills the address on the payment link', () => {
		const url = new URL(
			checkoutUrl('https://buy.stripe.com/test_abc', { account_id: 'acct-1', email: 'ada+pro@example.com' })
		);
		expect(url.origin + url.pathname).toBe('https://buy.stripe.com/test_abc');
		expect(url.searchParams.get('client_reference_id')).toBe('acct-1');
		expect(url.searchParams.get('prefilled_email')).toBe('ada+pro@example.com');
	});

	it('keeps what the link already asks for', () => {
		const url = new URL(
			checkoutUrl('https://buy.stripe.com/test_abc?locale=de', { account_id: 'a', email: 'b@example.com' })
		);
		expect(url.searchParams.get('locale')).toBe('de');
	});
});
