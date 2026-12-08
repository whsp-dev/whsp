import { describe, expect, test } from 'vitest';
import { reloadForUpdate } from './update';

/** A tab's session storage, in memory. */
function storage(): Storage {
	const items = new Map<string, string>();
	return {
		get length() {
			return items.size;
		},
		clear: () => items.clear(),
		getItem: (key) => items.get(key) ?? null,
		key: (index) => [...items.keys()][index] ?? null,
		removeItem: (key) => items.delete(key),
		setItem: (key, value) => items.set(key, value)
	};
}

describe('reloading for an update', () => {
	test('a build reloads a tab once and then says why instead', () => {
		const tab = storage();
		let reloads = 0;
		expect(reloadForUpdate(tab, () => reloads++, 'web/1.3.0')).toBe(true);
		expect(reloadForUpdate(tab, () => reloads++, 'web/1.3.0')).toBe(false);
		expect(reloads).toBe(1);
	});

	test('a newer build reloads again', () => {
		const tab = storage();
		let reloads = 0;
		reloadForUpdate(tab, () => reloads++, 'web/1.3.0');
		expect(reloadForUpdate(tab, () => reloads++, 'web/1.4.0')).toBe(true);
		expect(reloads).toBe(2);
	});

	test('a tab that cannot remember never reloads so it cannot loop', () => {
		let reloads = 0;
		expect(reloadForUpdate(null, () => reloads++, 'web/1.3.0')).toBe(false);
		expect(reloads).toBe(0);
	});
});
