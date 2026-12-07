import { describe, expect, it } from 'vitest';
import { popupChanges, readSeen, SEEN_KEY, startSeen, unseenReleases, writeSeen, type Release } from './changelog';

const releases: readonly Release[] = [
	{
		id: '2026-12-20',
		date: '2026-12-20',
		changes: [
			{ id: 'a', kind: 'new', notable: true },
			{ id: 'b', kind: 'fixed', notable: false }
		]
	},
	{
		id: '2026-12-12',
		date: '2026-12-12',
		changes: [
			{ id: 'c', kind: 'new', notable: true },
			{ id: 'd', kind: 'new', notable: true },
			{ id: 'e', kind: 'new', notable: true }
		]
	},
	{ id: '2026-12-06', date: '2026-12-06', changes: [{ id: 'f', kind: 'better', notable: true }] }
];

function memoryStorage(): Storage {
	const values = new Map<string, string>();
	return {
		get length() {
			return values.size;
		},
		clear: () => values.clear(),
		getItem: (key) => values.get(key) ?? null,
		key: (index) => [...values.keys()][index] ?? null,
		removeItem: (key) => values.delete(key),
		setItem: (key, value) => values.set(key, value)
	};
}

describe('unseenReleases', () => {
	it('shows nothing to a browser that kept nothing', () => {
		expect(unseenReleases(null, releases)).toEqual([]);
	});

	it('lists every release named after the one seen', () => {
		expect(unseenReleases('2026-12-06', releases).map((r) => r.id)).toEqual(['2026-12-20', '2026-12-12']);
	});

	it('lists every release to a browser that came before the first', () => {
		expect(unseenReleases('', releases)).toHaveLength(3);
	});

	it('lists nothing once the newest is seen or after a downgrade', () => {
		expect(unseenReleases('2026-12-20', releases)).toEqual([]);
		expect(unseenReleases('2027-01-01', releases)).toEqual([]);
	});
});

describe('popupChanges', () => {
	it('shows at most three notable changes and counts the rest', () => {
		const { shown, more } = popupChanges(unseenReleases('2026-12-06', releases));
		expect(shown.map((c) => c.id)).toEqual(['a', 'c', 'd']);
		expect(more).toBe(2);
	});

	it('shows nothing when no unseen change is notable', () => {
		const { shown, more } = popupChanges([
			{ id: 'x', date: 'x', changes: [{ id: 'b', kind: 'fixed', notable: false }] }
		]);
		expect(shown).toEqual([]);
		expect(more).toBe(1);
	});
});

describe('seen', () => {
	it('is kept under its key and read back', () => {
		const storage = memoryStorage();
		expect(readSeen(storage)).toBeNull();
		writeSeen('2026-12-12', storage);
		expect(storage.getItem(SEEN_KEY)).toBe('2026-12-12');
		expect(readSeen(storage)).toBe('2026-12-12');
	});

	it('reads as nothing kept where storage is off', () => {
		expect(readSeen(null)).toBeNull();
	});

	it('keeps an empty seen for a browser that signed in before so every release shows', () => {
		const storage = memoryStorage();
		startSeen(true, storage);
		expect(readSeen(storage)).toBe('');
	});

	it('leaves a kept seen alone', () => {
		const storage = memoryStorage();
		writeSeen('2026-12-12', storage);
		startSeen(true, storage);
		expect(readSeen(storage)).toBe('2026-12-12');
	});
});
