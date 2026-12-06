import type { StoredTopicKey } from '$lib/crypto';

// What a browser keeps so its notifications can show what messages say (docs/ARCHITECTURE.md, Security model 8), only once the
// person turns that on: one IndexedDB database, `whsp-push`, with one record. It names the account and, for each topic that isn't
// muted, its name and its secret key as a WebCrypto key that can't be exported. No session token, no `vault_data_key`, no password:
// nothing in it signs in or opens the vault. The page writes it when the session unlocks and the vault changes; the service worker
// reads it when a push comes. Turning the setting off, signing out and another account signing in delete it.

export const PUSH_DATABASE = 'whsp-push';
const VERSION = 1;
const STORE = 'keys';
const RECORD = 'state';

/** One topic a notification may name and open. */
export interface PushTopic {
	name: string;
	key: StoredTopicKey;
}

export interface PushKeys {
	accountId: string;
	topics: PushTopic[];
}

function done<T>(request: IDBRequest<T>): Promise<T> {
	return new Promise((resolve, reject) => {
		request.onsuccess = () => resolve(request.result);
		request.onerror = () => reject(request.error ?? new Error('IndexedDB request failed'));
	});
}

function openDatabase(factory: IDBFactory): Promise<IDBDatabase> {
	const request = factory.open(PUSH_DATABASE, VERSION);
	request.onupgradeneeded = () => request.result.createObjectStore(STORE);
	return done(request).then((db) => {
		// Another tab turning it off deletes the database: let go of it rather than block that.
		db.onversionchange = () => db.close();
		return db;
	});
}

/** Whether a stored record is what [saveKeys] writes; anything else reads as nothing kept. */
function isPushKeys(value: unknown): value is PushKeys {
	if (typeof value !== 'object' || value === null) return false;
	const record = value as Record<string, unknown>;
	return (
		typeof record.accountId === 'string' &&
		Array.isArray(record.topics) &&
		record.topics.every((topic: unknown) => {
			if (typeof topic !== 'object' || topic === null) return false;
			const t = topic as Record<string, unknown>;
			const key = t.key as Record<string, unknown> | null | undefined;
			return (
				typeof t.name === 'string' &&
				typeof key?.topicId === 'string' &&
				key.rawPub instanceof Uint8Array &&
				key.privateKey instanceof CryptoKey
			);
		})
	);
}

/** Replaces what's kept with [keys]. */
export async function saveKeys(keys: PushKeys, factory: IDBFactory = indexedDB): Promise<void> {
	const db = await openDatabase(factory);
	try {
		const tx = db.transaction(STORE, 'readwrite');
		tx.objectStore(STORE).put(keys, RECORD);
		await new Promise<void>((resolve, reject) => {
			tx.oncomplete = () => resolve();
			tx.onerror = () => reject(tx.error ?? new Error('IndexedDB transaction failed'));
			tx.onabort = () => reject(tx.error ?? new Error('IndexedDB transaction aborted'));
		});
	} finally {
		db.close();
	}
}

/** What's kept, or null when nothing is (the setting is off) or it can't be read. Reading makes no database where there is none. */
export async function loadKeys(factory: IDBFactory = indexedDB): Promise<PushKeys | null> {
	if (!(await factory.databases()).some((d) => d.name === PUSH_DATABASE)) return null;
	const db = await openDatabase(factory);
	try {
		const value: unknown = await done(db.transaction(STORE).objectStore(STORE).get(RECORD));
		return isPushKeys(value) ? value : null;
	} finally {
		db.close();
	}
}

/** Deletes the whole database. */
export async function deleteKeys(factory: IDBFactory = indexedDB): Promise<void> {
	await done(factory.deleteDatabase(PUSH_DATABASE));
}
