import { describe, expect, test } from 'vitest';
import { parseThemeChoice, resolveTheme } from './theme.svelte';

describe('theme', () => {
	test('a missing or unknown stored choice follows the system', () => {
		expect(parseThemeChoice(null)).toBe('system');
		expect(parseThemeChoice('sepia')).toBe('system');
		expect(parseThemeChoice('light')).toBe('light');
		expect(parseThemeChoice('dark')).toBe('dark');
	});

	test('the system choice shows what the system prefers and dark when it says nothing', () => {
		expect(resolveTheme('system', true)).toBe('light');
		expect(resolveTheme('system', false)).toBe('dark');
	});

	test('a picked theme wins over the system', () => {
		expect(resolveTheme('dark', true)).toBe('dark');
		expect(resolveTheme('light', false)).toBe('light');
	});
});
