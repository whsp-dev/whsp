import { expect, test } from 'vitest';
import { ServerClock } from './serverClock';

// The server's time from its answers' `Date` headers (docs/PROTOCOL.md §3, Sync, Expiry on the client).

const SERVER = Date.parse('Fri, 15 Jan 2027 08:00:00 GMT');

test('without an answer the device clock is the server time', () => {
	const clock = new ServerClock(() => 1_000);
	expect(clock.now()).toBe(1_000);
	expect(clock.measured).toBe(false);
});

test('a date header measures how far the device clock is off in either direction', () => {
	const device = { now: SERVER + 2 * 3_600_000 };
	const clock = new ServerClock(() => device.now);
	clock.heard('Fri, 15 Jan 2027 08:00:00 GMT');
	// To the second, so the middle of it.
	expect(clock.offsetMs).toBe(-2 * 3_600_000 + 500);
	expect(clock.measured).toBe(true);
	device.now += 10_000;
	expect(clock.now()).toBe(SERVER + 10_500);

	device.now = SERVER - 3_600_000;
	clock.heard('Fri, 15 Jan 2027 08:00:00 GMT');
	expect(clock.now()).toBe(SERVER + 500);
});

test('a missing or unreadable date changes nothing', () => {
	const clock = new ServerClock(() => SERVER);
	clock.heard(null);
	clock.heard('soon');
	expect(clock.offsetMs).toBe(0);
	expect(clock.measured).toBe(false);
});

test('a kept offset counts until an answer measures a new one', () => {
	const clock = new ServerClock(() => SERVER);
	clock.restore(null);
	expect(clock.offsetMs).toBe(0);
	clock.restore(-7_000);
	expect(clock.now()).toBe(SERVER - 7_000);
	clock.heard('Fri, 15 Jan 2027 08:00:00 GMT');
	clock.restore(-7_000);
	expect(clock.offsetMs).toBe(500);
});
