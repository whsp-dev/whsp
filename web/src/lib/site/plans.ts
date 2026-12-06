import { getLocale } from '$lib/paraglide/runtime';

// The limits of whsp.dev's plans, as the landing states them (PLAN.md, Limits). The server applies its own from settings
// (docs/PROTOCOL.md §6, deploy/whsp.env.example): a change here is a change there too, and to the privacy policy and terms.
export interface Plan {
	/** Euros a month. */
	price: number;
	topics: number;
	messagesPerDay: number;
	/** The longest a message is kept, in hours. */
	keptHours: number;
	devices: number;
}

export const FREE: Plan = { price: 0, topics: 5, messagesPerDay: 250, keptHours: 24, devices: 3 };

/** Not on sale yet: the landing marks it coming soon (PLAN.md L4). */
export const PRO: Plan = { price: 3, topics: 100, messagesPerDay: 10_000, keptHours: 7 * 24, devices: 20 };

/** [amount] in euros, in the page's locale, without decimals when it's whole: €3, not €3.00. */
export function formatEuros(amount: number, locale: string = getLocale()): string {
	return new Intl.NumberFormat(locale, {
		style: 'currency',
		currency: 'EUR',
		minimumFractionDigits: Number.isInteger(amount) ? 0 : 2
	}).format(amount);
}

/** [value] in the page's locale: 10,000 in English. */
export function formatCount(value: number, locale: string = getLocale()): string {
	return new Intl.NumberFormat(locale).format(value);
}
