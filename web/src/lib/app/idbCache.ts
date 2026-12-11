import type { NumberedMessage } from '$lib/api/client';
import {
	buried,
	EVERYTHING,
	filterKey,
	firstEpoch,
	floorFor,
	hasExpired,
	lowerFloor,
	MemoryCache,
	TOMBSTONE_MS,
	type CachedPage,
	type CacheFilter,
	type CacheStamp,
	type CacheWrite,
	type Expiry,
	type MessageCache,
	type OpenedCache,
	type WriteResult
} from './cache';

// The cache in IndexedDB, through the browser's own API: two stores, nothing that opens anything. `messages` holds each message as
// the server sent it, by id, with an index on `seq` (the order the lists page in), one on topic then `seq` (a topic's list) and one
// on `expires_at_ms` (what falls due next; a message without one isn't in it); `meta` holds one record: whose cache it is, its
// epoch, the cursor, how far down each list is complete, and the server clock's offset; and the tombstones, under
// `['removed', id]` (when) and `['topic_removed', topicId]` (the removal's seq, and when), kept there so the database needs no new
// version: a tab still running an older page would fail to open a newer one. One account at a time: opening another account's
// drops what was there, and signing out deletes the database. Every write is one transaction that reads `meta` first, so the
// tabs writing to it at once each see the last one's whole.

export const CACHE_DATABASE = 'whsp-cache';
/** 1: messages and meta; 2: the expiry index. */
const VERSION = 2;
const MESSAGES = 'messages';
const META = 'meta';
const META_KEY = 'state';
const EXPIRES = 'expires';

interface Meta {
	account_id: string;
	/** Absent in a cache kept before tabs were stamped: given one as it's opened. */
	epoch?: number;
	cursor: number | null;
	floors: Record<string, number>;
	/** Absent until an answer from the server measured it. */
	clock_offset_ms?: number;
	/** When tombstones were last pruned, by the server's clock. */
	pruned_at_ms?: number;
}

interface TopicTombstone {
	topic_id: string;
	seq: number;
	at: number;
}

const REMOVED = 'removed';
const TOPIC_REMOVED = 'topic_removed';
/** Every tombstone of one kind: a key array sorts after any string, so `[kind, []]` is above every `[kind, id]`. */
const tombstones = (kind: string) => IDBKeyRange.bound([kind], [kind, []]);
/** How often tombstones are pruned: they're many (one per message pushed out, at up to thousands a day) and keep a month. */
const PRUNE_EVERY_MS = 24 * 60 * 60 * 1000;

function isTopicTombstone(value: unknown): value is TopicTombstone {
	if (typeof value !== 'object' || value === null) return false;
	const t = value as Record<string, unknown>;
	return typeof t.topic_id === 'string' && typeof t.seq === 'number' && typeof t.at === 'number';
}

function done<T>(request: IDBRequest<T>): Promise<T> {
	return new Promise((resolve, reject) => {
		request.onsuccess = () => resolve(request.result);
		request.onerror = () => reject(request.error ?? new Error('IndexedDB request failed'));
	});
}

function committed(tx: IDBTransaction): Promise<void> {
	return new Promise((resolve, reject) => {
		tx.oncomplete = () => resolve();
		tx.onerror = () => reject(tx.error ?? new Error('IndexedDB transaction failed'));
		tx.onabort = () => reject(tx.error ?? new Error('IndexedDB transaction aborted'));
	});
}

function openDatabase(factory: IDBFactory): Promise<IDBDatabase> {
	const request = factory.open(CACHE_DATABASE, VERSION);
	request.onupgradeneeded = (event) => {
		const db = request.result;
		if (event.oldVersion < 1) {
			const messages = db.createObjectStore(MESSAGES, { keyPath: 'id' });
			messages.createIndex('seq', 'seq', { unique: true });
			messages.createIndex('topic_seq', ['topic_id', 'seq'], { unique: true });
			db.createObjectStore(META);
		}
		// Messages kept before it have no `expires_at_ms`: they stay out of the index and go when the server says so.
		if (event.oldVersion < 2) request.transaction?.objectStore(MESSAGES).createIndex(EXPIRES, 'expires_at_ms');
	};
	return done(request).then((db) => {
		// Another tab signing out deletes the database: let go of it rather than block that.
		db.onversionchange = () => db.close();
		return db;
	});
}

/** Whether a stored record is a message as the server sends it; anything else is skipped. */
function isMessage(value: unknown): value is NumberedMessage {
	if (typeof value !== 'object' || value === null) return false;
	const m = value as Record<string, unknown>;
	return (
		typeof m.id === 'string' &&
		typeof m.topic_id === 'string' &&
		typeof m.ciphertext === 'string' &&
		typeof m.seq === 'number' &&
		typeof m.priority === 'number' &&
		typeof m.created_at_ms === 'number' &&
		typeof m.version === 'number' &&
		(m.expires_at_ms === undefined || typeof m.expires_at_ms === 'number')
	);
}

/** Only the fields the server sent: nothing of this app's is written next to them. */
function stored(m: NumberedMessage): NumberedMessage {
	const kept: NumberedMessage = {
		id: m.id,
		topic_id: m.topic_id,
		version: m.version,
		ciphertext: m.ciphertext,
		created_at_ms: m.created_at_ms,
		priority: m.priority,
		seq: m.seq
	};
	if (m.expires_at_ms !== undefined) kept.expires_at_ms = m.expires_at_ms;
	return kept;
}

export class IdbCache implements MessageCache {
	readonly #factory: IDBFactory;
	#database: Promise<IDBDatabase> | null = null;

	constructor(factory: IDBFactory) {
		this.#factory = factory;
	}

	async open(accountId: string): Promise<OpenedCache> {
		const db = await this.#db();
		const tx = db.transaction([MESSAGES, META], 'readwrite');
		const store = tx.objectStore(META);
		const now = (await done(store.get(META_KEY))) as Meta | undefined;
		let meta: Meta;
		if (now?.account_id === accountId) {
			meta = now.epoch === undefined ? { ...now, epoch: firstEpoch(null) } : now;
			if (meta !== now) store.put(meta, META_KEY);
		} else {
			tx.objectStore(MESSAGES).clear();
			store.delete(tombstones(REMOVED));
			store.delete(tombstones(TOPIC_REMOVED));
			meta = { account_id: accountId, epoch: firstEpoch(now?.epoch ?? null), cursor: null, floors: {} };
			store.put(meta, META_KEY);
		}
		await committed(tx);
		return {
			cursor: meta.cursor,
			complete: meta.floors[filterKey(EVERYTHING)] !== undefined,
			stamp: { account: accountId, epoch: meta.epoch ?? 0 }
		};
	}

	async write(stamp: CacheStamp, write: CacheWrite): Promise<WriteResult> {
		const db = await this.#db();
		const tx = db.transaction([MESSAGES, META], 'readwrite');
		const messages = tx.objectStore(MESSAGES);
		const store = tx.objectStore(META);
		// Read first, and nothing but this transaction's own requests awaited until it commits: a tab's write lands whole, after
		// or before another's, never between.
		const meta = (await done(store.get(META_KEY))) as Meta | undefined;
		// Another account's now, or deleted by a sign-out in another tab: the transaction ends with nothing written.
		if (meta?.account_id !== stamp.account) return 'gone';
		const epoch = meta.epoch ?? 0;
		if (stamp.epoch !== epoch) return 'stale';
		const start = write.start === true;
		if (start) {
			messages.clear();
			store.delete(tombstones(REMOVED));
			store.delete(tombstones(TOPIC_REMOVED));
		}
		const at = write.at ?? Date.now();
		const incoming = [
			...(write.page ?? []),
			...(write.changes ?? []).flatMap((change) => (change.type === 'message' ? [change.message] : []))
		];
		const [found, topicRows] = await Promise.all([
			Promise.all(incoming.map((m) => done(store.getKey([REMOVED, m.id])))),
			done(store.getAll(tombstones(TOPIC_REMOVED)))
		]);
		const removed = new Set(incoming.filter((_, i) => found[i] !== undefined).map((m) => m.id));
		const topics = new Map(topicRows.filter(isTopicTombstone).map((t) => [t.topic_id, t.seq]));
		const put = (m: NumberedMessage) => {
			if (!buried(m, removed, topics)) messages.put(stored(m));
		};
		for (const message of write.page ?? []) put(message);
		for (const change of write.changes ?? []) {
			if (change.type === 'message') {
				put(change.message);
			} else if (change.type === 'removed') {
				messages.delete(change.id);
				removed.add(change.id);
				store.put(at, [REMOVED, change.id]);
			} else {
				const range = IDBKeyRange.bound([change.topic_id, 0], [change.topic_id, change.seq], false, true);
				const keys = await done(messages.index('topic_seq').getAllKeys(range));
				for (const key of keys) messages.delete(key);
				const left = topics.get(change.topic_id);
				if (left === undefined || left < change.seq) {
					topics.set(change.topic_id, change.seq);
					store.put({ topic_id: change.topic_id, seq: change.seq, at } satisfies TopicTombstone, [
						TOPIC_REMOVED,
						change.topic_id
					]);
				}
			}
		}
		if (start || write.cursor !== undefined || write.floor !== undefined || write.clockOffsetMs !== undefined) {
			const floors = start ? {} : meta.floors;
			const cursor = start ? null : meta.cursor;
			const next: Meta = {
				...meta,
				epoch: start ? epoch + 1 : epoch,
				cursor: write.cursor === undefined ? cursor : cursor === null ? write.cursor : Math.max(cursor, write.cursor),
				floors: write.floor === undefined ? floors : lowerFloor(floors, write.floor.filter, write.floor.seq)
			};
			if (write.clockOffsetMs !== undefined) next.clock_offset_ms = write.clockOffsetMs;
			store.put(next, META_KEY);
		}
		await committed(tx);
		return 'written';
	}

	async page(
		stamp: CacheStamp,
		filter: CacheFilter,
		before: number | null,
		limit: number,
		now = -Infinity
	): Promise<CachedPage> {
		const db = await this.#db();
		const tx = db.transaction([MESSAGES, META], 'readonly');
		const meta = (await done(tx.objectStore(META).get(META_KEY))) as Meta | undefined;
		const floor = meta?.account_id === stamp.account ? floorFor(meta.floors, filter) : null;
		const top = before ?? Infinity;
		// Nothing complete, or nothing between the floor and [before] (a range IndexedDB refuses to make).
		if (floor === null || top <= floor) return { messages: [], floor };
		const messages = tx.objectStore(MESSAGES);
		const request =
			filter.topic === null
				? messages.index('seq').openCursor(IDBKeyRange.bound(floor, top, false, true), 'prev')
				: messages
						.index('topic_seq')
						.openCursor(IDBKeyRange.bound([filter.topic, floor], [filter.topic, top], false, true), 'prev');
		const found: NumberedMessage[] = [];
		await new Promise<void>((resolve, reject) => {
			request.onerror = () => reject(request.error ?? new Error('IndexedDB cursor failed'));
			request.onsuccess = () => {
				const cursor = request.result;
				if (cursor === null) {
					resolve();
					return;
				}
				const value: unknown = cursor.value;
				if (isMessage(value) && value.priority >= filter.minPriority && !hasExpired(value, now)) found.push(value);
				if (found.length >= limit) resolve();
				else cursor.continue();
			};
		});
		return { messages: found, floor };
	}

	async get(stamp: CacheStamp, ids: readonly string[]): Promise<NumberedMessage[]> {
		const db = await this.#db();
		const tx = db.transaction([MESSAGES, META], 'readonly');
		const meta = (await done(tx.objectStore(META).get(META_KEY))) as Meta | undefined;
		if (meta?.account_id !== stamp.account) return [];
		const store = tx.objectStore(MESSAGES);
		const found = await Promise.all(ids.map((id) => done(store.get(id) as IDBRequest<unknown>)));
		return found.filter(isMessage);
	}

	async expire(stamp: CacheStamp, now: number, deleteBy: number | null): Promise<Expiry> {
		const db = await this.#db();
		const tx = db.transaction([MESSAGES, META], 'readwrite');
		const store = tx.objectStore(META);
		const meta = (await done(store.get(META_KEY))) as Meta | undefined;
		if (meta?.account_id !== stamp.account) return { due: [], next: null };
		const messages = tx.objectStore(MESSAGES);
		const index = messages.index(EXPIRES);
		// Ids only: a message's ciphertext can be 64 KB, and a day's worth of hidden ones is read on every check.
		const ids = (keys: IDBValidKey[]) => keys.filter((key) => typeof key === 'string');
		const due = ids(await done(index.getAllKeys(IDBKeyRange.upperBound(now))));
		if (deleteBy !== null)
			for (const id of ids(await done(index.getAllKeys(IDBKeyRange.upperBound(deleteBy))))) messages.delete(id);
		const after = await done(index.openKeyCursor(IDBKeyRange.lowerBound(now, true)));
		const next = typeof after?.key === 'number' ? after.key : null;
		if (meta.pruned_at_ms === undefined || meta.pruned_at_ms <= now - PRUNE_EVERY_MS) {
			const [removedKeys, removedAt, topicKeys, topicRows] = await Promise.all([
				done(store.getAllKeys(tombstones(REMOVED))),
				done(store.getAll(tombstones(REMOVED))),
				done(store.getAllKeys(tombstones(TOPIC_REMOVED))),
				done(store.getAll(tombstones(TOPIC_REMOVED)))
			]);
			const old = now - TOMBSTONE_MS;
			removedKeys.forEach((key, i) => {
				const at: unknown = removedAt[i];
				if (typeof at !== 'number' || at <= old) store.delete(key);
			});
			topicKeys.forEach((key, i) => {
				const row: unknown = topicRows[i];
				if (!isTopicTombstone(row) || row.at <= old) store.delete(key);
			});
			store.put({ ...meta, pruned_at_ms: now } satisfies Meta, META_KEY);
		}
		await committed(tx);
		return { due, next };
	}

	async clockOffset(): Promise<number | null> {
		const db = await this.#db();
		const meta = (await done(db.transaction(META, 'readonly').objectStore(META).get(META_KEY))) as Meta | undefined;
		return meta?.clock_offset_ms ?? null;
	}

	async destroy(): Promise<void> {
		const database = this.#database;
		this.#database = null;
		if (database !== null) (await database.catch(() => null))?.close();
		await done(this.#factory.deleteDatabase(CACHE_DATABASE));
	}

	/** The open database; opened again if another tab's sign-out closed it. */
	async #db(): Promise<IDBDatabase> {
		if (this.#database !== null) {
			const db = await this.#database;
			try {
				// A database closed under us throws here, rather than on the transaction that needs it.
				db.transaction(META, 'readonly').abort();
				return db;
			} catch {
				this.#database = null;
			}
		}
		this.#database = openDatabase(this.#factory);
		this.#database.catch(() => (this.#database = null));
		return this.#database;
	}
}

/**
 * The browser's cache: IndexedDB when the browser offers it, else one in memory, which lasts as long as the tab (a browser that
 * refuses storage).
 */
export function browserCache(): MessageCache {
	return typeof indexedDB === 'undefined' ? new MemoryCache() : new FallbackCache(new IdbCache(indexedDB));
}

/** IndexedDB until it fails to open (a private window that refuses it, a full disk), then memory for the rest of the tab. */
class FallbackCache implements MessageCache {
	#cache: MessageCache;

	constructor(cache: MessageCache) {
		this.#cache = cache;
	}

	async open(accountId: string): Promise<OpenedCache> {
		try {
			return await this.#cache.open(accountId);
		} catch {
			this.#cache = new MemoryCache();
			return this.#cache.open(accountId);
		}
	}

	write(stamp: CacheStamp, write: CacheWrite): Promise<WriteResult> {
		return this.#cache.write(stamp, write);
	}

	page(
		stamp: CacheStamp,
		filter: CacheFilter,
		before: number | null,
		limit: number,
		now?: number
	): Promise<CachedPage> {
		return this.#cache.page(stamp, filter, before, limit, now);
	}

	expire(stamp: CacheStamp, now: number, deleteBy: number | null): Promise<Expiry> {
		return this.#cache.expire(stamp, now, deleteBy);
	}

	clockOffset(): Promise<number | null> {
		return this.#cache.clockOffset();
	}

	get(stamp: CacheStamp, ids: readonly string[]): Promise<NumberedMessage[]> {
		return this.#cache.get(stamp, ids);
	}

	async destroy(): Promise<void> {
		await this.#cache.destroy();
		this.#cache = new IdbCache(indexedDB);
	}
}
