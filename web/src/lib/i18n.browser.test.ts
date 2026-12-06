import { afterEach, describe, expect, test } from 'vitest';
import { deleteKeys, loadPushLocale, savePushLocale } from '$lib/app/pushKeys';
import { chooseLocale, LOCALE_KEY, readStoredLocale, registerClientLocaleStrategy, writeStoredLocale } from './i18n';
import { customClientStrategies, getLocale } from './paraglide/runtime';

describe('explicit locale storage', () => {
	afterEach(async () => {
		localStorage.removeItem(LOCALE_KEY);
		await deleteKeys();
	});

	test('does not write localStorage on initial locale resolution', () => {
		registerClientLocaleStrategy();
		expect(getLocale()).toBe('en-GB');
		expect(localStorage.getItem(LOCALE_KEY)).toBeNull();
		expect(readStoredLocale()).toBeUndefined();
		expect(customClientStrategies.get('custom-storage')?.getLocale()).toBeUndefined();
	});

	test('ignores unknown stored values and reads valid ones', () => {
		localStorage.setItem(LOCALE_KEY, 'xx-YY');
		expect(readStoredLocale()).toBeUndefined();
		writeStoredLocale('en-GB');
		expect(localStorage.getItem(LOCALE_KEY)).toBe('en-GB');
		expect(readStoredLocale()).toBe('en-GB');
	});

	test('chooseLocale writes whsp.locale and updates whsp-push only when it exists', async () => {
		registerClientLocaleStrategy();
		await chooseLocale('en-GB');
		expect(localStorage.getItem(LOCALE_KEY)).toBe('en-GB');
		expect(await loadPushLocale()).toBeNull();

		localStorage.removeItem(LOCALE_KEY);
		await savePushLocale('en-GB');
		await chooseLocale('en-GB');
		expect(localStorage.getItem(LOCALE_KEY)).toBe('en-GB');
		expect(await loadPushLocale()).toBe('en-GB');
	});
});
