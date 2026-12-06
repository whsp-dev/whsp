import type { NumberedMessage } from '$lib/api/client';

// What the browser keeps between visits: the account's messages exactly as the server sent them (ciphertext, never opened here),
// the cursor of the last change applied (docs/PROTOCOL.md §3, Sync), how far down each list is known to be complete, and how far
// this device's clock is off the server's (`serverClock.ts`). A message whose `expires_at_ms` has passed is skipped by every read,
// and deleted by [MessageCache.expire] once the inbox is sure the server no longer holds it. No key,
// token or plaintext is ever written: without the password, what's stored opens nothing (docs/ARCHITECTURE.md, Security model).
// The browser's copy is IndexedDB (`idbCache.ts`); this file has the shapes and an in-memory copy for tests and for a browser that
// refuses storage.

/** An account's change, as the sync route and the account socket send it. */
export type Change =
	| { type: 'message'; message: NumberedMessage }
	| { type: 'removed'; id: string; topic_id: string; seq: number }
	| { type: 'topic_removed'; topic_id: string; seq: number };

/** The filters the server applies to history (docs/PROTOCOL.md §3, History): one topic or all, and the lowest priority shown. */
export interface CacheFilter {
	readonly topic: string | null;
	readonly minPriority: number;
}

export const EVERYTHING: CacheFilter = { topic: null, minPriority: 1 };

/** One write, applied whole or not at all. */
export interface CacheWrite {
	/** History read from the server: messages it holds, kept as they came. */
	readonly page?: readonly NumberedMessage[];
	/** The account's changes, applied in order. */
	readonly changes?: readonly Change[];
	/** The cursor once this write is applied. */
	readonly cursor?: number;
	/** Every message matching [filter] numbered [seq] and up is now held: a history page reached down to it. */
	readonly floor?: { readonly filter: CacheFilter; readonly seq: number };
	/** How far the server's clock is ahead of this device's, to judge expiry by after a reload. */
	readonly clockOffsetMs?: number;
}

/** What [MessageCache.expire] found: the ids of every message due, deleted or kept for now, and when the next one falls due. */
export interface Expiry {
	readonly due: readonly string[];
	/** The earliest `expires_at_ms` after the time asked about; null when no message held has one. */
	readonly next: number | null;
}

/** Cached messages, newest first, and the lowest `seq` they're complete down to: below [floor], ask the server. */
export interface CachedPage {
	readonly messages: NumberedMessage[];
	/** Null when nothing is known to be complete: ask the server for everything. `0`: the cache holds the whole history. */
	readonly floor: number | null;
}

export interface MessageCache {
	/** Opens [accountId]'s cache and gives its cursor; null when nothing is cached. Another account's cache is dropped first. */
	open(accountId: string): Promise<number | null>;
	write(write: CacheWrite): Promise<void>;
	/**
	 * Up to [limit] messages matching [filter] numbered below [before] (the newest when null), newest first, leaving out any that
	 * expired by [now] (the server's time; none are left out without it).
	 */
	page(filter: CacheFilter, before: number | null, limit: number, now?: number): Promise<CachedPage>;
	/** The messages with these ids that are still held, in no particular order. */
	get(ids: readonly string[]): Promise<NumberedMessage[]>;
	/**
	 * The messages that expired by [now], deleting those that expired by [deleteBy] too (none when null), and when the next one
	 * expires. Reads only the expiry index's keys, never the messages themselves.
	 */
	expire(now: number, deleteBy: number | null): Promise<Expiry>;
	/** The clock offset last written; null when none was. */
	clockOffset(): Promise<number | null>;
	/** Drops everything cached and the cursor: a cursor the server can't serve. */
	clear(): Promise<void>;
	/** Drops everything and the storage itself: signing out. */
	destroy(): Promise<void>;
}

/** The key a filter's floor is kept under. */
export function filterKey(filter: CacheFilter): string {
	return `${filter.topic ?? '*'}:${String(filter.minPriority)}`;
}

/** Whether [message] expired by [now]; one without `expires_at_ms` goes only when the server says so. */
export function hasExpired(message: { readonly expires_at_ms?: number }, now: number): boolean {
	return message.expires_at_ms !== undefined && message.expires_at_ms <= now;
}

export function matchesFilter(message: NumberedMessage, filter: CacheFilter): boolean {
	return (filter.topic === null || message.topic_id === filter.topic) && message.priority >= filter.minPriority;
}

/** How far down [filter]'s list is complete: what was read for it, or for everything, whichever reaches further. */
export function floorFor(floors: Readonly<Record<string, number>>, filter: CacheFilter): number | null {
	const all = floors[filterKey(EVERYTHING)];
	const own = floors[filterKey(filter)];
	if (all === undefined) return own ?? null;
	return own === undefined ? all : Math.min(all, own);
}

/** [floors] with [filter]'s lowered to [seq]; a floor only ever goes down, as more of the history is read. */
export function lowerFloor(
	floors: Readonly<Record<string, number>>,
	filter: CacheFilter,
	seq: number
): Record<string, number> {
	const key = filterKey(filter);
	const now = floors[key];
	return { ...floors, [key]: now === undefined ? seq : Math.min(now, seq) };
}

/** The cache in memory: for tests, and for a browser that refuses IndexedDB (it lasts as long as the tab). */
export class MemoryCache implements MessageCache {
	#account: string | null = null;
	#cursor: number | null = null;
	#floors: Record<string, number> = {};
	#clockOffset: number | null = null;
	#messages = new Map<string, NumberedMessage>();

	open(accountId: string): Promise<number | null> {
		if (this.#account !== accountId) this.#reset();
		this.#account = accountId;
		return Promise.resolve(this.#cursor);
	}

	write(write: CacheWrite): Promise<void> {
		for (const message of write.page ?? []) this.#messages.set(message.id, message);
		for (const change of write.changes ?? []) {
			if (change.type === 'message') this.#messages.set(change.message.id, change.message);
			else if (change.type === 'removed') this.#messages.delete(change.id);
			else
				for (const [id, m] of this.#messages)
					if (m.topic_id === change.topic_id && m.seq < change.seq) this.#messages.delete(id);
		}
		if (write.cursor !== undefined) this.#cursor = write.cursor;
		if (write.floor !== undefined) this.#floors = lowerFloor(this.#floors, write.floor.filter, write.floor.seq);
		if (write.clockOffsetMs !== undefined) this.#clockOffset = write.clockOffsetMs;
		return Promise.resolve();
	}

	page(filter: CacheFilter, before: number | null, limit: number, now = -Infinity): Promise<CachedPage> {
		const floor = floorFor(this.#floors, filter);
		if (floor === null) return Promise.resolve({ messages: [], floor });
		const messages = [...this.#messages.values()]
			.filter(
				(m) => m.seq >= floor && (before === null || m.seq < before) && matchesFilter(m, filter) && !hasExpired(m, now)
			)
			.sort((a, b) => b.seq - a.seq)
			.slice(0, limit);
		return Promise.resolve({ messages, floor });
	}

	get(ids: readonly string[]): Promise<NumberedMessage[]> {
		return Promise.resolve(ids.flatMap((id) => this.#messages.get(id) ?? []));
	}

	expire(now: number, deleteBy: number | null): Promise<Expiry> {
		const due: string[] = [];
		let next: number | null = null;
		for (const [id, m] of this.#messages) {
			if (m.expires_at_ms === undefined) continue;
			if (m.expires_at_ms <= now) {
				due.push(id);
				if (deleteBy !== null && m.expires_at_ms <= deleteBy) this.#messages.delete(id);
			} else if (next === null || m.expires_at_ms < next) {
				next = m.expires_at_ms;
			}
		}
		return Promise.resolve({ due, next });
	}

	clockOffset(): Promise<number | null> {
		return Promise.resolve(this.#clockOffset);
	}

	clear(): Promise<void> {
		const account = this.#account;
		this.#reset();
		this.#account = account;
		return Promise.resolve();
	}

	destroy(): Promise<void> {
		this.#reset();
		return Promise.resolve();
	}

	#reset(): void {
		this.#account = null;
		this.#cursor = null;
		this.#floors = {};
		this.#clockOffset = null;
		this.#messages = new Map();
	}
}
