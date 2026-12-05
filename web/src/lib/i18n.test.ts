import { describe, expect, it } from 'vitest';
import { dateLocale, localized } from './i18n';

describe('date locale', () => {
	it('takes the browser variant of the page language', () => {
		expect(dateLocale(['de-DE', 'en-US', 'en-GB'])).toBe('en-US');
	});

	it('takes the page locale when the browser has no variant of its language', () => {
		expect(dateLocale(['de-DE', 'fr'])).toBe('en-GB');
	});

	it('matches languages whatever their case', () => {
		expect(dateLocale(['EN-au'])).toBe('EN-au');
	});
});

describe('localized', () => {
	it('picks the version for the page locale', () => {
		expect(localized({ 'en-GB': 'policy' })).toBe('policy');
	});
});
