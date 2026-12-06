import { describe, expect, it } from 'vitest';
import { FREE, PRO, formatCount, formatEuros } from './plans';

describe('plans', () => {
	it('writes a whole price in euros without decimals', () => {
		expect(formatEuros(3, 'en-GB')).toBe('€3');
		expect(formatEuros(0, 'en-GB')).toBe('€0');
	});

	it('keeps the cents of a price that has them', () => {
		expect(formatEuros(2.5, 'en-GB')).toBe('€2.50');
	});

	it('writes counts with the locale grouping', () => {
		expect(formatCount(10_000, 'en-GB')).toBe('10,000');
		expect(formatCount(10_000, 'de-DE')).toBe('10.000');
	});

	it('gives pro at least what free has', () => {
		expect(PRO.topics).toBeGreaterThanOrEqual(FREE.topics);
		expect(PRO.messagesPerDay).toBeGreaterThanOrEqual(FREE.messagesPerDay);
		expect(PRO.keptHours).toBeGreaterThanOrEqual(FREE.keptHours);
		expect(PRO.devices).toBeGreaterThanOrEqual(FREE.devices);
	});
});
