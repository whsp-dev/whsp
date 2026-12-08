import type { DeviceEntry } from './session.svelte';

// The account page's device list (docs/PROTOCOL.md §4, Devices; design/devices.html): how recently each device was active, which
// one to suggest replacing when there's no room, and whether there is room. The cap is only ever the server's: null is none.

const DAY_MS = 86_400_000;

/** A device not active for this many days reads idle: amber, and it says when the server's sweep deletes it. */
export const IDLE_AFTER_DAYS = 14;

/**
 * How recently a device was active (`registered_at_ms`), as its row says it: in days on this device's calendar, as the app says it,
 * since a device registers again at most once a day.
 */
export type Activity =
	| { kind: 'today' }
	| { kind: 'yesterday' }
	| { kind: 'days'; days: number }
	| { kind: 'inactive'; days: number; goesAtMs: number };

/** The calendar day [ms] falls on here, counted from 1970-01-01. */
export function localDay(ms: number): number {
	const date = new Date(ms);
	return Math.round(Date.UTC(date.getFullYear(), date.getMonth(), date.getDate()) / DAY_MS);
}

/** [device]'s activity by the server's clock [now]; [dayOf] is the calendar day a time falls on (this device's, unless a test says). */
export function activity(device: DeviceEntry, now: number, dayOf: (ms: number) => number = localDay): Activity {
	const idleDays = Math.floor(Math.max(0, now - device.registeredAtMs) / DAY_MS);
	if (idleDays >= IDLE_AFTER_DAYS) return { kind: 'inactive', days: idleDays, goesAtMs: device.expiresAtMs };
	const days = dayOf(now) - dayOf(device.registeredAtMs);
	if (days <= 0) return { kind: 'today' };
	if (days === 1) return { kind: 'yesterday' };
	return { kind: 'days', days };
}

/** Whether [count] devices fill a cap of [max]; never with no cap. */
export function isFull(count: number, max: number | null): boolean {
	return max !== null && count >= max;
}

/** [devices] with [currentId]'s first, the rest as the server gave them (most recently active first). */
export function withCurrentFirst(devices: readonly DeviceEntry[], currentId: string | null): DeviceEntry[] {
	const current = devices.filter((d) => d.id === currentId);
	return [...current, ...devices.filter((d) => d.id !== currentId)];
}

/**
 * The device to suggest replacing when there's no room: of those other than [currentId], the one active longest ago, then added
 * longest ago. Null when there's no other.
 */
export function suggestion(devices: readonly DeviceEntry[], currentId: string | null): DeviceEntry | null {
	let oldest: DeviceEntry | null = null;
	for (const device of devices) {
		if (device.id === currentId) continue;
		if (
			oldest === null ||
			device.registeredAtMs < oldest.registeredAtMs ||
			(device.registeredAtMs === oldest.registeredAtMs && device.createdAtMs < oldest.createdAtMs)
		)
			oldest = device;
	}
	return oldest;
}
