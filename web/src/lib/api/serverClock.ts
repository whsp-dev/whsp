// The server's time, as this browser best knows it (docs/PROTOCOL.md §3, Sync, Expiry on the client). A message's `expires_at_ms`
// is by the server's clock, and this device's can be wrong, so every answer's `Date` header says how far off it is. The offset is
// kept with the cache, so it holds offline and after a reload; until a first answer or a kept offset, the device's own clock is it.

/** HTTP dates go to the second: the server's time was somewhere in that second, so the middle of it is the best guess. */
const HALF_SECOND_MS = 500;

export class ServerClock {
	readonly #device: () => number;
	#offsetMs = 0;
	#measured = false;

	/** [device] is this device's clock; a test passes its own. */
	constructor(device: () => number = Date.now) {
		this.#device = device;
	}

	/** How far the server's clock is ahead of this device's, in milliseconds. */
	get offsetMs(): number {
		return this.#offsetMs;
	}

	/** Whether an answer from the server has set the offset since the page loaded. */
	get measured(): boolean {
		return this.#measured;
	}

	/** The server's time now, in epoch milliseconds. */
	now(): number {
		return this.#device() + this.#offsetMs;
	}

	/** An answer arrived with this `Date` header: the offset is measured from it. A missing or unreadable one changes nothing. */
	heard(date: string | null): void {
		if (date === null) return;
		const server = Date.parse(date);
		if (Number.isNaN(server)) return;
		this.#offsetMs = server + HALF_SECOND_MS - this.#device();
		this.#measured = true;
	}

	/** The offset kept from an earlier visit, for while no answer has come; one measured since the page loaded wins. */
	restore(offsetMs: number | null): void {
		if (offsetMs !== null && !this.#measured) this.#offsetMs = offsetMs;
	}
}
