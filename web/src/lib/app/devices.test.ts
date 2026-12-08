import { expect, test } from 'vitest';
import { activity, isFull, localDay, suggestion, withCurrentFirst } from './devices';
import type { DeviceEntry } from './session.svelte';

const HOUR = 3_600_000;
const DAY = 24 * HOUR;
const NOW = 1_800_000_000_000;

function device(id: string, activeAgoMs: number, addedAgoMs = activeAgoMs, at = NOW): DeviceEntry {
	return {
		id,
		kind: 'device',
		name: id,
		createdAtMs: at - addedAgoMs,
		registeredAtMs: at - activeAgoMs,
		expiresAtMs: at - activeAgoMs + 60 * DAY
	};
}

/** The UTC calendar day, so these tests read the same in every time zone. */
const utcDay = (ms: number) => Math.floor(ms / DAY);

test('activity reads calendar days then inactive with when it goes', () => {
	const noon = utcDay(NOW) * DAY + 12 * HOUR;
	expect(activity(device('a', 11 * HOUR, 11 * HOUR, noon), noon, utcDay)).toEqual({ kind: 'today' });
	expect(activity(device('a', 13 * HOUR, 13 * HOUR, noon), noon, utcDay)).toEqual({ kind: 'yesterday' });
	expect(activity(device('a', 13 * DAY, 13 * DAY, noon), noon, utcDay)).toEqual({ kind: 'days', days: 13 });
	expect(activity(device('a', 41 * DAY), NOW, utcDay)).toEqual({
		kind: 'inactive',
		days: 41,
		goesAtMs: NOW + 19 * DAY
	});
});

test('a device the server says was active after now reads active today', () => {
	expect(activity(device('a', -HOUR), NOW, utcDay)).toEqual({ kind: 'today' });
});

test('the calendar day is this device’s own', () => {
	const date = new Date(2026, 11, 8, 23, 30);
	expect(localDay(date.getTime())).toBe(localDay(new Date(2026, 11, 8, 0, 15).getTime()));
	expect(localDay(new Date(2026, 11, 9, 0, 15).getTime()) - localDay(date.getTime())).toBe(1);
});

test('a cap is full at its count and no cap is never full', () => {
	expect(isFull(2, 3)).toBe(false);
	expect(isFull(3, 3)).toBe(true);
	expect(isFull(500, null)).toBe(false);
});

test('this browser comes first and the rest keep the server order', () => {
	const list = [device('a', 1), device('me', 2), device('b', 3)];
	expect(withCurrentFirst(list, 'me').map((d) => d.id)).toEqual(['me', 'a', 'b']);
	expect(withCurrentFirst(list, null).map((d) => d.id)).toEqual(['a', 'me', 'b']);
});

test('the suggestion is the other device inactive the longest then added the longest ago', () => {
	const list = [
		device('a', HOUR),
		device('me', 90 * DAY),
		device('b', 40 * DAY, 50 * DAY),
		device('c', 40 * DAY, 60 * DAY)
	];
	expect(suggestion(list, 'me')?.id).toBe('c');
	expect(suggestion([device('me', 1)], 'me')).toBeNull();
});
