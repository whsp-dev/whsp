import type { DeviceEntry } from './session.svelte';

// The account page's device list (docs/PROTOCOL.md §4, Devices; design/devices.html): how recently each device was active, which
// one to suggest replacing when there's no room, and whether there is room. The cap is only ever the server's: null is none.

const HOUR_MS = 3_600_000;
const DAY_MS = 24 * HOUR_MS;

/** A device not active for this many days reads idle: amber, and it says when the server's sweep deletes it. */
export const IDLE_AFTER_DAYS = 14;

/** How recently a device was active (`registered_at_ms`), as its row says it. */
export type Activity =
	| { kind: 'now' }
	| { kind: 'hours'; hours: number }
	| { kind: 'yesterday' }
	| { kind: 'days'; days: number }
	| { kind: 'inactive'; days: number; goesAtMs: number };

/** [device]'s activity by the server's clock [now]. */
export function activity(device: DeviceEntry, now: number): Activity {
	const since = Math.max(0, now - device.registeredAtMs);
	const days = Math.floor(since / DAY_MS);
	if (days >= IDLE_AFTER_DAYS) return { kind: 'inactive', days, goesAtMs: device.expiresAtMs };
	if (days >= 2) return { kind: 'days', days };
	if (days === 1) return { kind: 'yesterday' };
	const hours = Math.floor(since / HOUR_MS);
	return hours === 0 ? { kind: 'now' } : { kind: 'hours', hours };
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
