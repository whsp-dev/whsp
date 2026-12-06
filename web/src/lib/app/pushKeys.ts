import type { StoredTopicKey } from '$lib/crypto';
import { toLocale, type Locale } from '$lib/paraglide/runtime';

// What a browser keeps so its notifications can show what messages say (docs/ARCHITECTURE.md, Security model 8) and use the
// chosen language, only once notifications are turned on: one IndexedDB database, `whsp-push`, with two records. `locale` keeps
// the browser's display language even when message content is off; `state` keeps the account and, for each topic that isn't
// muted, its name and its secret key as a WebCrypto key that can't be exported. No session token, no `vault_data_key`, no password:
// nothing in it signs in or opens the vault. Turning notifications off or signing out deletes the database.

export const PUSH_DATABASE = 'whsp-push';
const VERSION = 1;
const STORE = 'keys';
const RECORD = 'state';
const LOCALE_RECORD = 'locale';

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

async function hasPushDatabase(factory: IDBFactory): Promise<boolean> {
	return (await factory.databases()).some((d) => d.name === PUSH_DATABASE);
}

function finish(tx: IDBTransaction): Promise<void> {
	return new Promise<void>((resolve, reject) => {
		tx.oncomplete = () => resolve();
		tx.onerror = () => reject(tx.error ?? new Error('IndexedDB transaction failed'));
		tx.onabort = () => reject(tx.error ?? new Error('IndexedDB transaction aborted'));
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
		await finish(tx);
	} finally {
		db.close();
	}
}

/** Deletes the kept topic keys while leaving the database (and its kept locale) intact. */
export async function clearKeys(factory: IDBFactory = indexedDB): Promise<void> {
	if (!(await hasPushDatabase(factory))) return;
	const db = await openDatabase(factory);
	try {
		const tx = db.transaction(STORE, 'readwrite');
		tx.objectStore(STORE).delete(RECORD);
		await finish(tx);
	} finally {
		db.close();
	}
}

/** What's kept, or null when nothing is (the setting is off) or it can't be read. Reading makes no database where there is none. */
export async function loadKeys(factory: IDBFactory = indexedDB): Promise<PushKeys | null> {
	if (!(await hasPushDatabase(factory))) return null;
	const db = await openDatabase(factory);
	try {
		const value: unknown = await done(db.transaction(STORE).objectStore(STORE).get(RECORD));
		return isPushKeys(value) ? value : null;
	} finally {
		db.close();
	}
}

/** Saves [locale] for the service worker, creating `whsp-push` when notifications are on. */
export async function savePushLocale(locale: Locale, factory: IDBFactory = indexedDB): Promise<void> {
	const db = await openDatabase(factory);
	try {
		const tx = db.transaction(STORE, 'readwrite');
		tx.objectStore(STORE).put(locale, LOCALE_RECORD);
		await finish(tx);
	} finally {
		db.close();
	}
}

/** Updates the stored notification locale only if `whsp-push` already exists (notifications are on in this browser). */
export async function updatePushLocaleIfPresent(locale: Locale, factory?: IDBFactory): Promise<void> {
	const idb = factory ?? (typeof indexedDB === 'undefined' ? undefined : indexedDB);
	if (idb === undefined || !(await hasPushDatabase(idb))) return;
	await savePushLocale(locale, idb);
}

/** Reads the stored notification locale, or null when `whsp-push` is absent or has no valid locale. */
export async function loadPushLocale(factory: IDBFactory = indexedDB): Promise<Locale | null> {
	if (!(await hasPushDatabase(factory))) return null;
	const db = await openDatabase(factory);
	try {
		const value: unknown = await done(db.transaction(STORE).objectStore(STORE).get(LOCALE_RECORD));
		return toLocale(value) ?? null;
	} finally {
		db.close();
	}
}

/** Deletes the whole database. */
export async function deleteKeys(factory: IDBFactory = indexedDB): Promise<void> {
	await done(factory.deleteDatabase(PUSH_DATABASE));
}
