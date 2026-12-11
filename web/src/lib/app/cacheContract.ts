import { expect, test } from 'vitest';
import type { NumberedMessage } from '$lib/api/client';
import {
	EVERYTHING,
	TOMBSTONE_MS,
	type CacheStamp,
	type CacheWrite,
	type CacheFilter,
	type MessageCache
} from './cache';

// What every cache does, whatever it keeps its messages in: the memory cache runs these in Node (`cache.test.ts`), IndexedDB in
// Chromium and WebKit (`idbCache.browser.test.ts`).

function message(seq: number, topic = 'ta', priority = 3): NumberedMessage {
	return {
		id: `m${String(seq)}`,
		topic_id: topic,
		version: 1,
		ciphertext: `sealed-${String(seq)}`,
		created_at_ms: 1_800_000_000_000 + seq,
		priority,
		seq
	};
}

/** A message that expires at [expiresAtMs]. */
function expiring(seq: number, expiresAtMs: number): NumberedMessage {
	return { ...message(seq), expires_at_ms: expiresAtMs };
}

const seqs = (page: { messages: NumberedMessage[] }) => page.messages.map((m) => m.seq);
const DAY = 24 * 60 * 60 * 1000;

/** One tab's use of [cache]: each call stamped with what it last opened, as the inbox does. */
export function tab(cache: MessageCache) {
	let stamp: CacheStamp = { account: '', epoch: -1 };
	return {
		async open(account: string) {
			const opened = await cache.open(account);
			stamp = opened.stamp;
			return opened.cursor;
		},
		async complete(account: string) {
			return (await cache.open(account)).complete;
		},
		async write(write: CacheWrite) {
			const result = await cache.write(stamp, write);
			if (result === 'written' && write.start === true) stamp = { ...stamp, epoch: stamp.epoch + 1 };
			return result;
		},
		page: (filter: CacheFilter, before: number | null, limit: number, now?: number) =>
			cache.page(stamp, filter, before, limit, now),
		get: (ids: readonly string[]) => cache.get(stamp, ids),
		expire: (now: number, deleteBy: number | null) => cache.expire(stamp, now, deleteBy),
		clockOffset: () => cache.clockOffset(),
		destroy: () => cache.destroy()
	};
}

export function cacheContract(make: () => Promise<MessageCache>): void {
	test('a new cache has no cursor and knows nothing to be complete', async () => {
		const cache = tab(await make());
		expect(await cache.open('a1')).toBeNull();
		expect(await cache.page(EVERYTHING, null, 50)).toEqual({ messages: [], floor: null });
	});

	test('a first page and its cursor come back newest first after opening again', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		await cache.write({ page: [message(5), message(3), message(2)], cursor: 6, floor: { filter: EVERYTHING, seq: 2 } });
		expect(await cache.open('a1')).toBe(6);
		const page = await cache.page(EVERYTHING, null, 50);
		expect(seqs(page)).toEqual([5, 3, 2]);
		expect(page.floor).toBe(2);
		// Kept exactly as the server sent it.
		expect(page.messages[0]).toEqual(message(5));
	});

	test('another account opening the cache drops what the first one kept', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		await cache.write({ page: [message(1)], cursor: 1, floor: { filter: EVERYTHING, seq: 0 } });
		expect(await cache.open('a2')).toBeNull();
		expect(await cache.get(['m1'])).toEqual([]);
	});

	test('changes apply in order and move the cursor', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		await cache.write({ page: [message(2, 'tb'), message(1)], cursor: 2, floor: { filter: EVERYTHING, seq: 0 } });
		await cache.write({
			changes: [
				{ type: 'message', message: message(3) },
				{ type: 'message', message: message(4, 'tb') },
				{ type: 'removed', id: 'm3', topic_id: 'ta', seq: 5 },
				{ type: 'removed', id: 'never-had', topic_id: 'ta', seq: 6 },
				{ type: 'topic_removed', topic_id: 'tb', seq: 7 },
				{ type: 'message', message: message(8, 'tb') }
			],
			cursor: 8
		});
		expect(await cache.open('a1')).toBe(8);
		// The topic's messages before it left go; one after belongs to the topic registered again.
		expect(seqs(await cache.page(EVERYTHING, null, 50))).toEqual([8, 1]);
	});

	test('pages go down from before and stop at the limit', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		await cache.write({
			page: [1, 2, 3, 4, 5, 6].map((s) => message(s)),
			cursor: 6,
			floor: { filter: EVERYTHING, seq: 0 }
		});
		expect(seqs(await cache.page(EVERYTHING, null, 2))).toEqual([6, 5]);
		expect(seqs(await cache.page(EVERYTHING, 5, 2))).toEqual([4, 3]);
		expect(seqs(await cache.page(EVERYTHING, 2, 2))).toEqual([1]);
	});

	test('a page from the floor down is empty and says where the floor is', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		await cache.write({ page: [message(8), message(7)], cursor: 8, floor: { filter: EVERYTHING, seq: 7 } });
		expect(await cache.page(EVERYTHING, 7, 50)).toEqual({ messages: [], floor: 7 });
		expect(await cache.page({ topic: 'ta', minPriority: 1 }, 7, 50)).toEqual({ messages: [], floor: 7 });
		expect(await cache.page(EVERYTHING, 3, 50)).toEqual({ messages: [], floor: 7 });
	});

	test('nothing below the floor is offered since it may have gaps', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		// A topic's page read further down than everything's: its messages fill only part of the range below the floor.
		await cache.write({ page: [message(9), message(8)], cursor: 9, floor: { filter: EVERYTHING, seq: 8 } });
		const onlyTa = { topic: 'ta', minPriority: 1 };
		await cache.write({ page: [message(4), message(2)], floor: { filter: onlyTa, seq: 2 } });
		expect(await cache.page(EVERYTHING, null, 50)).toMatchObject({ floor: 8 });
		expect(seqs(await cache.page(EVERYTHING, null, 50))).toEqual([9, 8]);
		const topicPage = await cache.page(onlyTa, null, 50);
		expect(seqs(topicPage)).toEqual([9, 8, 4, 2]);
		expect(topicPage.floor).toBe(2);
	});

	test('a floor only goes down', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		await cache.write({ page: [message(5)], cursor: 5, floor: { filter: EVERYTHING, seq: 5 } });
		await cache.write({ floor: { filter: EVERYTHING, seq: 0 } });
		await cache.write({ floor: { filter: EVERYTHING, seq: 4 } });
		expect((await cache.page(EVERYTHING, null, 50)).floor).toBe(0);
	});

	test('topic and priority filters keep what matches', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		await cache.write({
			page: [message(6, 'tb', 5), message(5, 'ta', 1), message(4, 'ta', 4), message(3, 'tb', 2), message(2, 'ta', 5)],
			cursor: 6,
			floor: { filter: EVERYTHING, seq: 0 }
		});
		expect(seqs(await cache.page({ topic: 'ta', minPriority: 1 }, null, 50))).toEqual([5, 4, 2]);
		expect(seqs(await cache.page({ topic: null, minPriority: 4 }, null, 50))).toEqual([6, 4, 2]);
		expect(seqs(await cache.page({ topic: 'ta', minPriority: 4 }, 4, 50))).toEqual([2]);
		expect(seqs(await cache.page({ topic: null, minPriority: 4 }, null, 2))).toEqual([6, 4]);
	});

	test('messages are found by id', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		await cache.write({ page: [message(1), message(2)], cursor: 2 });
		const found = await cache.get(['m2', 'gone', 'm1']);
		expect(found.map((m) => m.id).sort()).toEqual(['m1', 'm2']);
	});

	test('a page leaves out what expired by the time asked about and fills its limit from older ones', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		await cache.write({
			page: [expiring(5, 500), expiring(4, 100), message(3), expiring(2, 200), expiring(1, 900)],
			cursor: 5,
			floor: { filter: EVERYTHING, seq: 0 }
		});
		expect(seqs(await cache.page(EVERYTHING, null, 50))).toEqual([5, 4, 3, 2, 1]);
		expect(seqs(await cache.page(EVERYTHING, null, 2, 200))).toEqual([5, 3]);
		expect(seqs(await cache.page({ topic: 'ta', minPriority: 1 }, 5, 50, 500))).toEqual([3, 1]);
		// Kept exactly as the server sent it, expiry and all.
		expect(await cache.get(['m5'])).toEqual([expiring(5, 500)]);
	});

	test('expiring gives what is due and deletes only what expired by the margin', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		await cache.write({
			page: [expiring(4, 400), expiring(3, 300), message(2), expiring(1, 100)],
			cursor: 4,
			floor: { filter: EVERYTHING, seq: 0 }
		});
		const expiry = await cache.expire(300, 100);
		expect([...expiry.due].sort()).toEqual(['m1', 'm3']);
		expect(expiry.next).toBe(400);
		// Due but not past the margin: still held, for a clock that turns out wrong.
		expect((await cache.get(['m1', 'm2', 'm3', 'm4'])).map((m) => m.id).sort()).toEqual(['m2', 'm3', 'm4']);
		// A message without an expiry never falls due.
		// Without a margin (connected: the server's removal is on its way) nothing is deleted.
		const connected = await cache.expire(10_000, null);
		expect([...connected.due].sort()).toEqual(['m3', 'm4']);
		expect(connected.next).toBeNull();
		expect((await cache.get(['m2', 'm3', 'm4'])).map((m) => m.id).sort()).toEqual(['m2', 'm3', 'm4']);
		const late = await cache.expire(10_000, 10_000);
		expect([...late.due].sort()).toEqual(['m3', 'm4']);
		expect(late.next).toBeNull();
		expect((await cache.get(['m2', 'm3', 'm4'])).map((m) => m.id)).toEqual(['m2']);
	});

	test('the clock offset is kept with the cursor and goes with the account', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		expect(await cache.clockOffset()).toBeNull();
		await cache.write({ clockOffsetMs: -1_500 });
		await cache.write({ cursor: 2 });
		expect(await cache.open('a1')).toBe(2);
		expect(await cache.clockOffset()).toBe(-1_500);
		await cache.open('a2');
		expect(await cache.clockOffset()).toBeNull();
	});

	test('destroying leaves nothing for the next opening', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		await cache.write({ page: [message(1)], cursor: 1, floor: { filter: EVERYTHING, seq: 0 } });
		await cache.destroy();
		expect(await cache.open('a1')).toBeNull();
		expect(await cache.get(['m1'])).toEqual([]);
	});

	test('a message a removal reached first stays gone whichever tab writes it later', async () => {
		const shared = await make();
		const [a, b] = [tab(shared), tab(shared)];
		await a.open('a1');
		await b.open('a1');
		await a.write({ page: [message(2)], cursor: 2, floor: { filter: EVERYTHING, seq: 0 } });
		await a.write({
			changes: [
				{ type: 'message', message: message(3) },
				{ type: 'removed', id: 'm3', topic_id: 'ta', seq: 5 }
			],
			cursor: 5
		});
		// A tab behind the other, and a history page read before the removal.
		expect(await b.write({ changes: [{ type: 'message', message: message(3) }], cursor: 3 })).toBe('written');
		await b.write({ page: [message(3), message(2)] });
		expect(seqs(await a.page(EVERYTHING, null, 50))).toEqual([2]);
		// The cursor only goes up.
		expect(await a.open('a1')).toBe(5);
	});

	test('a removed topic keeps its older messages out and lets the ones after in', async () => {
		const shared = await make();
		const [a, b] = [tab(shared), tab(shared)];
		await a.open('a1');
		await b.open('a1');
		await a.write({ page: [message(4, 'ta'), message(3, 'tb')], cursor: 4, floor: { filter: EVERYTHING, seq: 0 } });
		await a.write({ changes: [{ type: 'topic_removed', topic_id: 'ta', seq: 10 }], cursor: 10 });
		await b.write({ page: [message(12, 'ta'), message(4, 'ta')] });
		await b.write({ changes: [{ type: 'message', message: message(6, 'ta') }], cursor: 6 });
		expect(seqs(await a.page(EVERYTHING, null, 50))).toEqual([12, 3]);
	});

	test('starting over drops everything the cache held and refuses the other tabs', async () => {
		const shared = await make();
		const [a, b] = [tab(shared), tab(shared)];
		await a.open('a1');
		await b.open('a1');
		await a.write({ page: [message(2), message(1)], cursor: 20, floor: { filter: EVERYTHING, seq: 0 } });
		await a.write({ changes: [{ type: 'removed', id: 'm7', topic_id: 'ta', seq: 21 }], cursor: 21 });
		// A server restored from a backup numbers from lower again, and may hold what was removed since.
		expect(
			await a.write({ start: true, page: [message(8), message(7)], cursor: 8, floor: { filter: EVERYTHING, seq: 7 } })
		).toBe('written');
		expect(await a.open('a1')).toBe(8);
		expect(await a.page(EVERYTHING, null, 50)).toEqual({ messages: [message(8), message(7)], floor: 7 });
		// What the other tab read or heard before can't land after.
		expect(await b.write({ changes: [{ type: 'message', message: message(30) }], cursor: 30 })).toBe('stale');
		expect(await b.write({ page: [message(1)], floor: { filter: EVERYTHING, seq: 0 } })).toBe('stale');
		expect(await b.write({ start: true, page: [], cursor: 40 })).toBe('stale');
		expect(await a.open('a1')).toBe(8);
		expect(seqs(await a.page(EVERYTHING, null, 50))).toEqual([8, 7]);
		// Opened again, it writes.
		await b.open('a1');
		expect(await b.write({ changes: [{ type: 'message', message: message(9) }], cursor: 9 })).toBe('written');
	});

	test('of two tabs starting an empty cache only the first does', async () => {
		const shared = await make();
		const [a, b] = [tab(shared), tab(shared)];
		await a.open('a1');
		await b.open('a1');
		expect(await a.complete('a1')).toBe(false);
		expect(await a.write({ start: true, page: [message(5)], cursor: 6, floor: { filter: EVERYTHING, seq: 5 } })).toBe(
			'written'
		);
		expect(await b.write({ start: true, page: [message(9)], cursor: 9, floor: { filter: EVERYTHING, seq: 9 } })).toBe(
			'stale'
		);
		expect(await a.complete('a1')).toBe(true);
		expect(await a.page(EVERYTHING, null, 50)).toEqual({ messages: [message(5)], floor: 5 });
	});

	test('a tab whose cache is another account now or was deleted writes and reads nothing', async () => {
		const shared = await make();
		const [a, b] = [tab(shared), tab(shared)];
		await a.open('a1');
		await a.write({ page: [expiring(1, 100)], cursor: 1, floor: { filter: EVERYTHING, seq: 0 } });
		await b.open('a2');
		expect(await a.write({ page: [message(2)], cursor: 2, floor: { filter: EVERYTHING, seq: 0 } })).toBe('gone');
		await b.write({ page: [expiring(3, 100)], cursor: 3, floor: { filter: EVERYTHING, seq: 0 } });
		expect(await a.page(EVERYTHING, null, 50)).toEqual({ messages: [], floor: null });
		expect(await a.get(['m3'])).toEqual([]);
		expect(await a.expire(200, null)).toEqual({ due: [], next: null });
		expect(seqs(await b.page(EVERYTHING, null, 50))).toEqual([3]);
		await b.destroy();
		expect(await b.write({ changes: [{ type: 'message', message: message(4) }], cursor: 4 })).toBe('gone');
		expect(await b.open('a2')).toBeNull();
	});

	test('a tombstone keeps a message out for 30 days and then goes', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		const at = 1_000_000;
		await cache.write({ page: [], cursor: 1, floor: { filter: EVERYTHING, seq: 0 } });
		await cache.write({ changes: [{ type: 'removed', id: 'm1', topic_id: 'ta', seq: 2 }], cursor: 2, at });
		await cache.expire(at + TOMBSTONE_MS - DAY, null);
		await cache.write({ page: [message(1)] });
		expect(seqs(await cache.page(EVERYTHING, null, 50))).toEqual([]);
		await cache.expire(at + TOMBSTONE_MS, null);
		await cache.write({ page: [message(1)] });
		expect(seqs(await cache.page(EVERYTHING, null, 50))).toEqual([1]);
	});

	test('another account opening the cache drops its tombstones', async () => {
		const cache = tab(await make());
		await cache.open('a1');
		await cache.write({ changes: [{ type: 'removed', id: 'm1', topic_id: 'ta', seq: 2 }], cursor: 2 });
		await cache.open('a2');
		await cache.write({ page: [message(1)], cursor: 1, floor: { filter: EVERYTHING, seq: 0 } });
		expect(seqs(await cache.page(EVERYTHING, null, 50))).toEqual([1]);
	});
}
