import type { NumberedMessage } from '$lib/api/client';

// What the browser keeps between visits: the account's messages exactly as the server sent them (ciphertext, never opened here),
// the cursor of the last change applied (docs/PROTOCOL.md §3, Sync), how far down each list is known to be complete, and how far
// this device's clock is off the server's (`serverClock.ts`). A message whose `expires_at_ms` has passed is skipped by every read,
// and deleted by [MessageCache.expire] once the inbox is sure the server no longer holds it. No key,
// token or plaintext is ever written: without the password, what's stored opens nothing (docs/ARCHITECTURE.md, Security model).
// The browser's copy is IndexedDB (`idbCache.ts`); this file has the shapes and an in-memory copy for tests and for a browser that
// refuses storage.
//
// Every tab of the browser follows the account on its own socket and writes to the one cache, so the cache keeps its rule (its
// messages are those the server held at its cursor) whatever order their writes land in: each removal leaves a tombstone that a
// late copy of the message can't get past, the cursor only goes up, and a write is stamped with the account and epoch its tab
// opened. Starting the cache again (a first page, a cursor the server can't serve) moves it to a new epoch, so nothing a tab read
// or heard before can land after it: that tab's writes are refused, and it begins again from what's there.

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

/**
 * How long a tombstone is kept: the longest any server keeps a message (`WHSP_MAX_TTL` is at most 30 d), so what it removed has
 * expired by then.
 */
export const TOMBSTONE_MS = 30 * 24 * 60 * 60 * 1000;

/** Which cache a tab opened: its account, and the epoch it found. Every write carries it. */
export interface CacheStamp {
	readonly account: string;
	readonly epoch: number;
}

/** What [MessageCache.open] found. */
export interface OpenedCache {
	/** Null when nothing is cached. */
	readonly cursor: number | null;
	/** Whether the newest page of everything is held: a cache with a cursor and none is started again. */
	readonly complete: boolean;
	readonly stamp: CacheStamp;
}

/**
 * `written`; `stale`: another tab started the cache again since this one opened it, so this tab begins again from it; `gone`:
 * the cache is another account's now, or was deleted (a sign-out elsewhere), so this tab leaves it alone.
 */
export type WriteResult = 'written' | 'stale' | 'gone';

/** One write, applied whole or not at all. */
export interface CacheWrite {
	/**
	 * Starts the cache again from a newest page: drops everything in it, sets the cursor exactly, and moves the cache to the next
	 * epoch. The tombstones go too: no write from before can land any more, and a server restored from a backup may hold again
	 * what they name.
	 */
	readonly start?: boolean;
	/** When the write is made, by the server's clock: dates its tombstones. */
	readonly at?: number;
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
	/** Opens [accountId]'s cache. Another account's cache is dropped first, and a new one starts at a new epoch. */
	open(accountId: string): Promise<OpenedCache>;
	/**
	 * Applies [write] if the cache is still [stamp]'s account's and at its epoch. Removals apply, and leave tombstones; a message
	 * (a change or a page's) that a tombstone names is skipped.
	 */
	write(stamp: CacheStamp, write: CacheWrite): Promise<WriteResult>;
	/**
	 * Up to [limit] messages matching [filter] numbered below [before] (the newest when null), newest first, leaving out any that
	 * expired by [now] (the server's time; none are left out without it). Nothing, and no floor, when the cache isn't [stamp]'s
	 * account's.
	 */
	page(stamp: CacheStamp, filter: CacheFilter, before: number | null, limit: number, now?: number): Promise<CachedPage>;
	/** The messages with these ids that are still held, in no particular order; none when the cache isn't [stamp]'s account's. */
	get(stamp: CacheStamp, ids: readonly string[]): Promise<NumberedMessage[]>;
	/**
	 * The messages that expired by [now], deleting those that expired by [deleteBy] too (none when null), and when the next one
	 * expires; tombstones older than [TOMBSTONE_MS] go too. Reads only the expiry index's keys, never the messages themselves.
	 * Nothing when the cache isn't [stamp]'s account's.
	 */
	expire(stamp: CacheStamp, now: number, deleteBy: number | null): Promise<Expiry>;
	/** The clock offset last written; null when none was. */
	clockOffset(): Promise<number | null>;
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

/** The epoch a new cache starts at: never one an earlier cache of this browser had, so no tab's old stamp fits it. */
export function firstEpoch(after: number | null, now: number = Date.now()): number {
	return Math.max(now, (after ?? 0) + 1);
}

/** Whether a message is one a tombstone names: removed itself, or of a topic removed after it. */
export function buried(
	message: NumberedMessage,
	removed: { has(id: string): boolean },
	topicRemoved: { get(topicId: string): number | undefined }
): boolean {
	const left = topicRemoved.get(message.topic_id);
	return removed.has(message.id) || (left !== undefined && message.seq < left);
}

/**
 * The cache in memory, which lasts as long as the tab: for tests (two inboxes on one are two tabs), a browser that refuses
 * IndexedDB, and a tab that lost the shared one.
 */
export class MemoryCache implements MessageCache {
	#account: string | null = null;
	#epoch = 0;
	#cursor: number | null = null;
	#floors: Record<string, number> = {};
	#clockOffset: number | null = null;
	#messages = new Map<string, NumberedMessage>();
	/** Removed message ids, and when. */
	#removed = new Map<string, number>();
	/** Removed topics: the seq of the removal, and when. */
	#topicRemoved = new Map<string, { seq: number; at: number }>();

	open(accountId: string): Promise<OpenedCache> {
		if (this.#account !== accountId) {
			const epoch = this.#account === null ? null : this.#epoch;
			this.#reset();
			this.#account = accountId;
			this.#epoch = firstEpoch(epoch);
		}
		return Promise.resolve({
			cursor: this.#cursor,
			complete: this.#floors[filterKey(EVERYTHING)] !== undefined,
			stamp: { account: accountId, epoch: this.#epoch }
		});
	}

	write(stamp: CacheStamp, write: CacheWrite): Promise<WriteResult> {
		if (this.#account !== stamp.account) return Promise.resolve('gone');
		if (stamp.epoch !== this.#epoch) return Promise.resolve('stale');
		const at = write.at ?? Date.now();
		const topics = { get: (id: string) => this.#topicRemoved.get(id)?.seq };
		const put = (m: NumberedMessage) => {
			if (!buried(m, this.#removed, topics)) this.#messages.set(m.id, m);
		};
		if (write.start === true) {
			this.#messages = new Map();
			this.#removed = new Map();
			this.#topicRemoved = new Map();
			this.#floors = {};
			this.#cursor = null;
			this.#epoch++;
		}
		for (const message of write.page ?? []) put(message);
		for (const change of write.changes ?? []) {
			if (change.type === 'message') {
				put(change.message);
			} else if (change.type === 'removed') {
				this.#messages.delete(change.id);
				this.#removed.set(change.id, at);
			} else {
				for (const [id, m] of this.#messages)
					if (m.topic_id === change.topic_id && m.seq < change.seq) this.#messages.delete(id);
				const left = this.#topicRemoved.get(change.topic_id);
				if (left === undefined || left.seq < change.seq)
					this.#topicRemoved.set(change.topic_id, { seq: change.seq, at });
			}
		}
		if (write.cursor !== undefined)
			this.#cursor = write.start === true ? write.cursor : Math.max(this.#cursor ?? write.cursor, write.cursor);
		if (write.floor !== undefined) this.#floors = lowerFloor(this.#floors, write.floor.filter, write.floor.seq);
		if (write.clockOffsetMs !== undefined) this.#clockOffset = write.clockOffsetMs;
		return Promise.resolve('written');
	}

	page(
		stamp: CacheStamp,
		filter: CacheFilter,
		before: number | null,
		limit: number,
		now = -Infinity
	): Promise<CachedPage> {
		const floor = this.#account === stamp.account ? floorFor(this.#floors, filter) : null;
		if (floor === null) return Promise.resolve({ messages: [], floor });
		const messages = [...this.#messages.values()]
			.filter(
				(m) => m.seq >= floor && (before === null || m.seq < before) && matchesFilter(m, filter) && !hasExpired(m, now)
			)
			.sort((a, b) => b.seq - a.seq)
			.slice(0, limit);
		return Promise.resolve({ messages, floor });
	}

	get(stamp: CacheStamp, ids: readonly string[]): Promise<NumberedMessage[]> {
		if (this.#account !== stamp.account) return Promise.resolve([]);
		return Promise.resolve(ids.flatMap((id) => this.#messages.get(id) ?? []));
	}

	expire(stamp: CacheStamp, now: number, deleteBy: number | null): Promise<Expiry> {
		if (this.#account !== stamp.account) return Promise.resolve({ due: [], next: null });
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
		for (const [id, at] of this.#removed) if (at <= now - TOMBSTONE_MS) this.#removed.delete(id);
		for (const [id, { at }] of this.#topicRemoved) if (at <= now - TOMBSTONE_MS) this.#topicRemoved.delete(id);
		return Promise.resolve({ due, next });
	}

	clockOffset(): Promise<number | null> {
		return Promise.resolve(this.#clockOffset);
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
		this.#removed = new Map();
		this.#topicRemoved = new Map();
	}
}
