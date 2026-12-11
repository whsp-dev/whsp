import { afterEach, describe, expect, test } from 'vitest';
import type { NumberedMessage } from '$lib/api/client';
import { EVERYTHING } from './cache';
import { cacheContract, tab } from './cacheContract';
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
		const cache = tab(await fresh());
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
			expect(await read('meta')).toEqual([
				{ account_id: 'a1', epoch: expect.any(Number) as unknown, cursor: 1, floors: { '*:1': 0 } }
			]);
		} finally {
			db.close();
		}
	});

	test('a cache from before expiry keeps its messages and they go only when the server says so', async () => {
		await new IdbCache(indexedDB).destroy();
		// The first version's database, as an earlier visit left it.
		const old = await new Promise<IDBDatabase>((resolve, reject) => {
			const request = indexedDB.open(CACHE_DATABASE, 1);
			request.onupgradeneeded = () => {
				const messages = request.result.createObjectStore('messages', { keyPath: 'id' });
				messages.createIndex('seq', 'seq', { unique: true });
				messages.createIndex('topic_seq', ['topic_id', 'seq'], { unique: true });
				const meta = request.result.createObjectStore('meta');
				messages.put({ id: 'm1', topic_id: 't', version: 1, ciphertext: 'old', created_at_ms: 1, priority: 3, seq: 1 });
				meta.put({ account_id: 'a1', cursor: 1, floors: { '*:1': 0 } }, 'state');
			};
			request.onsuccess = () => resolve(request.result);
			request.onerror = () => reject(new Error('open failed'));
		});
		old.close();

		const cache = tab(new IdbCache(indexedDB));
		expect(await cache.open('a1')).toBe(1);
		await cache.write({
			changes: [
				{
					type: 'message',
					message: {
						id: 'm2',
						topic_id: 't',
						version: 1,
						ciphertext: 'new',
						created_at_ms: 2,
						priority: 3,
						seq: 2,
						expires_at_ms: 50
					}
				}
			],
			cursor: 2
		});
		expect(await cache.expire(100, 100)).toEqual({ due: ['m2'], next: null });
		expect((await cache.page(EVERYTHING, null, 50, 100)).messages.map((m) => m.id)).toEqual(['m1']);
	});

	test('signing out in another tab deletes the database and this one writes nothing until it opens again', async () => {
		const cache = tab(await fresh());
		await cache.open('a1');
		await cache.write({ page: [message(1)], cursor: 3, floor: { filter: EVERYTHING, seq: 0 } });
		await new IdbCache(indexedDB).destroy();
		expect(await cache.page(EVERYTHING, null, 50)).toEqual({ messages: [], floor: null });
		expect(await cache.write({ page: [message(2)], cursor: 4, floor: { filter: EVERYTHING, seq: 0 } })).toBe('gone');
		expect(await cache.open('a1')).toBeNull();
		expect(await cache.get(['m1', 'm2'])).toEqual([]);
	});

	test('two tabs on one database each see the other’s writes whole', async () => {
		const [a, b] = [tab(await fresh()), tab(new IdbCache(indexedDB))];
		await a.open('a1');
		await b.open('a1');
		await a.write({ start: true, page: [message(2), message(1)], cursor: 2, floor: { filter: EVERYTHING, seq: 0 } });
		// Written at once: a late page of the other tab, its removal, and a start over.
		const results = await Promise.all([
			b.write({ page: [message(1)] }),
			a.write({ changes: [{ type: 'removed', id: 'm1', topic_id: 'ta', seq: 3 }], cursor: 3 }),
			b.write({ changes: [{ type: 'message', message: message(1) }], cursor: 1 })
		]);
		expect(results).toEqual(['stale', 'written', 'stale']);
		expect(await a.page(EVERYTHING, null, 50)).toEqual({ messages: [message(2)], floor: 0 });
		await b.open('a1');
		expect(await b.write({ page: [message(1)] })).toBe('written');
		expect(seqs(await b.page(EVERYTHING, null, 50))).toEqual([2]);
	});
});

function message(seq: number): NumberedMessage {
	return {
		id: `m${String(seq)}`,
		topic_id: 'ta',
		version: 1,
		ciphertext: `sealed-${String(seq)}`,
		created_at_ms: 1_800_000_000_000 + seq,
		priority: 3,
		seq
	};
}

const seqs = (page: { messages: NumberedMessage[] }) => page.messages.map((m) => m.seq);
