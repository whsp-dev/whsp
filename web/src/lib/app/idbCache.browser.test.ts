import { afterEach, describe, expect, test } from 'vitest';
import { EVERYTHING } from './cache';
import { cacheContract } from './cacheContract';
import { CACHE_DATABASE, IdbCache } from './idbCache';

// The real IndexedDB, in Chromium and WebKit: each test starts from no database and leaves none behind.

async function fresh(): Promise<IdbCache> {
	await new IdbCache(indexedDB).destroy();
	return new IdbCache(indexedDB);
}

describe('indexeddb cache', () => {
	afterEach(async () => {
		await new IdbCache(indexedDB).destroy();
	});

	cacheContract(fresh);

	test('what is stored is the server’s fields and the cursor and nothing else', async () => {
		const cache = await fresh();
		await cache.open('a1');
		await cache.write({
			page: [{ id: 'm1', topic_id: 't', version: 1, ciphertext: 'sealed', created_at_ms: 1, priority: 3, seq: 1 }],
			cursor: 1,
			floor: { filter: EVERYTHING, seq: 0 }
		});
		const db = await new Promise<IDBDatabase>((resolve, reject) => {
			const request = indexedDB.open(CACHE_DATABASE);
			request.onsuccess = () => resolve(request.result);
			request.onerror = () => reject(new Error('open failed'));
		});
		try {
			const read = (store: string) =>
				new Promise<unknown[]>((resolve, reject) => {
					const request = db.transaction(store).objectStore(store).getAll();
					request.onsuccess = () => resolve(request.result);
					request.onerror = () => reject(new Error('read failed'));
				});
			expect(await read('messages')).toEqual([
				{ id: 'm1', topic_id: 't', version: 1, ciphertext: 'sealed', created_at_ms: 1, priority: 3, seq: 1 }
			]);
			expect(await read('meta')).toEqual([{ account_id: 'a1', cursor: 1, floors: { '*:1': 0 } }]);
		} finally {
			db.close();
		}
	});

	test('signing out in another tab deletes the database and this one carries on in a new one', async () => {
		const cache = await fresh();
		await cache.open('a1');
		await cache.write({ cursor: 3 });
		await new IdbCache(indexedDB).destroy();
		expect(await cache.page(EVERYTHING, null, 50)).toEqual({ messages: [], floor: null });
		// This tab is still signed in: it carries on from its own cursor, with nothing older kept.
		await cache.write({ cursor: 4 });
		expect(await cache.open('a1')).toBe(4);
		expect(await cache.page(EVERYTHING, null, 50)).toEqual({ messages: [], floor: null });
	});
});
