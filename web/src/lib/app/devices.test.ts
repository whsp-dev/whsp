import { expect, test } from 'vitest';
import { activity, isFull, suggestion, withCurrentFirst } from './devices';
import type { DeviceEntry } from './session.svelte';

const HOUR = 3_600_000;
const DAY = 24 * HOUR;
const NOW = 1_800_000_000_000;

function device(id: string, activeAgoMs: number, addedAgoMs = activeAgoMs): DeviceEntry {
	return {
		id,
		kind: 'device',
		name: id,
		createdAtMs: NOW - addedAgoMs,
		registeredAtMs: NOW - activeAgoMs,
		expiresAtMs: NOW - activeAgoMs + 60 * DAY
	};
}

test('activity reads hours then yesterday then days then inactive with when it goes', () => {
	expect(activity(device('a', 20 * 60_000), NOW)).toEqual({ kind: 'now' });
	expect(activity(device('a', 2 * HOUR), NOW)).toEqual({ kind: 'hours', hours: 2 });
	expect(activity(device('a', DAY + HOUR), NOW)).toEqual({ kind: 'yesterday' });
	expect(activity(device('a', 13 * DAY), NOW)).toEqual({ kind: 'days', days: 13 });
	expect(activity(device('a', 41 * DAY), NOW)).toEqual({ kind: 'inactive', days: 41, goesAtMs: NOW + 19 * DAY });
});

test('a device the server says was active after now reads active now', () => {
	expect(activity(device('a', -HOUR), NOW)).toEqual({ kind: 'now' });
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
