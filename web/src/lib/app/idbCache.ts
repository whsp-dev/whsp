import type { NumberedMessage } from '$lib/api/client';
import {
	floorFor,
	lowerFloor,
	MemoryCache,
	type CachedPage,
	type CacheFilter,
	type CacheWrite,
	type MessageCache
} from './cache';

// The cache in IndexedDB, through the browser's own API: two stores, nothing that opens anything. `messages` holds each message as
// the server sent it, by id, with an index on `seq` (the order the lists page in) and one on topic then `seq` (a topic's list);
// `meta` holds one record: whose cache it is, the cursor, and how far down each list is complete. One account at a time: opening
// another account's drops what was there, and signing out deletes the database.

export const CACHE_DATABASE = 'whsp-cache';
const VERSION = 1;
const MESSAGES = 'messages';
const META = 'meta';
const META_KEY = 'state';

interface Meta {
	account_id: string;
	cursor: number | null;
	floors: Record<string, number>;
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
	request.onupgradeneeded = () => {
		const db = request.result;
		const messages = db.createObjectStore(MESSAGES, { keyPath: 'id' });
		messages.createIndex('seq', 'seq', { unique: true });
		messages.createIndex('topic_seq', ['topic_id', 'seq'], { unique: true });
		db.createObjectStore(META);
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
		typeof m.version === 'number'
	);
}

/** Only the fields the server sent: nothing of this app's is written next to them. */
function stored(m: NumberedMessage): NumberedMessage {
	return {
		id: m.id,
		topic_id: m.topic_id,
		version: m.version,
		ciphertext: m.ciphertext,
		created_at_ms: m.created_at_ms,
		priority: m.priority,
		seq: m.seq
	};
}

export class IdbCache implements MessageCache {
	readonly #factory: IDBFactory;
	#database: Promise<IDBDatabase> | null = null;
	#account: string | null = null;

	constructor(factory: IDBFactory) {
		this.#factory = factory;
	}

	async open(accountId: string): Promise<number | null> {
		this.#account = accountId;
		const db = await this.#db();
		const tx = db.transaction([MESSAGES, META], 'readwrite');
		const meta = tx.objectStore(META);
		const now = (await done(meta.get(META_KEY))) as Meta | undefined;
		let cursor: number | null = null;
		if (now?.account_id === accountId) {
			cursor = now.cursor;
		} else {
			tx.objectStore(MESSAGES).clear();
			meta.put({ account_id: accountId, cursor: null, floors: {} } satisfies Meta, META_KEY);
		}
		await committed(tx);
		return cursor;
	}

	async write(write: CacheWrite): Promise<void> {
		const db = await this.#db();
		const tx = db.transaction([MESSAGES, META], 'readwrite');
		const messages = tx.objectStore(MESSAGES);
		for (const message of write.page ?? []) messages.put(stored(message));
		for (const change of write.changes ?? []) {
			if (change.type === 'message') {
				messages.put(stored(change.message));
			} else if (change.type === 'removed') {
				messages.delete(change.id);
			} else {
				const range = IDBKeyRange.bound([change.topic_id, 0], [change.topic_id, change.seq], false, true);
				const keys = await done(messages.index('topic_seq').getAllKeys(range));
				for (const key of keys) messages.delete(key);
			}
		}
		if (write.cursor !== undefined || write.floor !== undefined) {
			const store = tx.objectStore(META);
			const meta = ((await done(store.get(META_KEY))) as Meta | undefined) ?? this.#fresh();
			const next: Meta = {
				account_id: meta.account_id,
				cursor: write.cursor ?? meta.cursor,
				floors: write.floor === undefined ? meta.floors : lowerFloor(meta.floors, write.floor.filter, write.floor.seq)
			};
			store.put(next, META_KEY);
		}
		await committed(tx);
	}

	async page(filter: CacheFilter, before: number | null, limit: number): Promise<CachedPage> {
		const db = await this.#db();
		const tx = db.transaction([MESSAGES, META], 'readonly');
		const meta = (await done(tx.objectStore(META).get(META_KEY))) as Meta | undefined;
		const floor = meta === undefined ? null : floorFor(meta.floors, filter);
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
				if (isMessage(value) && value.priority >= filter.minPriority) found.push(value);
				if (found.length >= limit) resolve();
				else cursor.continue();
			};
		});
		return { messages: found, floor };
	}

	async get(ids: readonly string[]): Promise<NumberedMessage[]> {
		const db = await this.#db();
		const store = db.transaction(MESSAGES, 'readonly').objectStore(MESSAGES);
		const found = await Promise.all(ids.map((id) => done(store.get(id) as IDBRequest<unknown>)));
		return found.filter(isMessage);
	}

	async clear(): Promise<void> {
		const db = await this.#db();
		const tx = db.transaction([MESSAGES, META], 'readwrite');
		tx.objectStore(MESSAGES).clear();
		tx.objectStore(META).put(this.#fresh(), META_KEY);
		await committed(tx);
	}

	async destroy(): Promise<void> {
		const database = this.#database;
		this.#database = null;
		this.#account = null;
		if (database !== null) (await database.catch(() => null))?.close();
		await done(this.#factory.deleteDatabase(CACHE_DATABASE));
	}

	#fresh(): Meta {
		return { account_id: this.#account ?? '', cursor: null, floors: {} };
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

	async open(accountId: string): Promise<number | null> {
		try {
			return await this.#cache.open(accountId);
		} catch {
			this.#cache = new MemoryCache();
			return this.#cache.open(accountId);
		}
	}

	write(write: CacheWrite): Promise<void> {
		return this.#cache.write(write);
	}

	page(filter: CacheFilter, before: number | null, limit: number): Promise<CachedPage> {
		return this.#cache.page(filter, before, limit);
	}

	get(ids: readonly string[]): Promise<NumberedMessage[]> {
		return this.#cache.get(ids);
	}

	clear(): Promise<void> {
		return this.#cache.clear();
	}

	async destroy(): Promise<void> {
		await this.#cache.destroy();
		this.#cache = new IdbCache(indexedDB);
	}
}
