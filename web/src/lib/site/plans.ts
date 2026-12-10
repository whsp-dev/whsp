import { getLocale } from '$lib/paraglide/runtime';

// The limits of whsp.dev's plans, as the landing and the terms state them (PLAN.md, Limits). The server applies its own from
// settings (docs/PROTOCOL.md §6), and the web app and the phone app show whatever it says, so a new free limit is this file,
// deploy/whsp.env.example's free plan line (plans.test.ts holds the two together) and the host's settings.
export interface Plan {
	/** Euros a month. */
	price: number;
	/** Euros a year: two months free. */
	priceYearly: number;
	topics: number;
	messagesPerDay: number;
	/** The longest a message is kept, in hours. */
	keptHours: number;
	devices: number;
}

export const FREE: Plan = { price: 0, priceYearly: 0, topics: 5, messagesPerDay: 250, keptHours: 24, devices: 3 };

/** Sold on whsp.dev through Stripe (docs/PROTOCOL.md §6, Plans); the server's `WHSP_PRO_` settings hold the same caps. */
export const PRO: Plan = {
	price: 3,
	priceYearly: 30,
	topics: 100,
	messagesPerDay: 5_000,
	keptHours: 7 * 24,
	devices: 20
};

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
