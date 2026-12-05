import { expect, test } from 'vitest';
import type { NumberedMessage } from '$lib/api/client';
import { EVERYTHING, type MessageCache } from './cache';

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

const seqs = (page: { messages: NumberedMessage[] }) => page.messages.map((m) => m.seq);

export function cacheContract(make: () => Promise<MessageCache>): void {
	test('a new cache has no cursor and knows nothing to be complete', async () => {
		const cache = await make();
		expect(await cache.open('a1')).toBeNull();
		expect(await cache.page(EVERYTHING, null, 50)).toEqual({ messages: [], floor: null });
	});

	test('a first page and its cursor come back newest first after opening again', async () => {
		const cache = await make();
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
		const cache = await make();
		await cache.open('a1');
		await cache.write({ page: [message(1)], cursor: 1, floor: { filter: EVERYTHING, seq: 0 } });
		expect(await cache.open('a2')).toBeNull();
		expect(await cache.get(['m1'])).toEqual([]);
	});

	test('changes apply in order and move the cursor', async () => {
		const cache = await make();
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
		const cache = await make();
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
		const cache = await make();
		await cache.open('a1');
		await cache.write({ page: [message(8), message(7)], cursor: 8, floor: { filter: EVERYTHING, seq: 7 } });
		expect(await cache.page(EVERYTHING, 7, 50)).toEqual({ messages: [], floor: 7 });
		expect(await cache.page({ topic: 'ta', minPriority: 1 }, 7, 50)).toEqual({ messages: [], floor: 7 });
		expect(await cache.page(EVERYTHING, 3, 50)).toEqual({ messages: [], floor: 7 });
	});

	test('nothing below the floor is offered since it may have gaps', async () => {
		const cache = await make();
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
		const cache = await make();
		await cache.open('a1');
		await cache.write({ page: [message(5)], cursor: 5, floor: { filter: EVERYTHING, seq: 5 } });
		await cache.write({ floor: { filter: EVERYTHING, seq: 0 } });
		await cache.write({ floor: { filter: EVERYTHING, seq: 4 } });
		expect((await cache.page(EVERYTHING, null, 50)).floor).toBe(0);
	});

	test('topic and priority filters keep what matches', async () => {
		const cache = await make();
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
		const cache = await make();
		await cache.open('a1');
		await cache.write({ page: [message(1), message(2)], cursor: 2 });
		const found = await cache.get(['m2', 'gone', 'm1']);
		expect(found.map((m) => m.id).sort()).toEqual(['m1', 'm2']);
	});

	test('clearing drops the messages and the cursor but keeps the account', async () => {
		const cache = await make();
		await cache.open('a1');
		await cache.write({ page: [message(1)], cursor: 1, floor: { filter: EVERYTHING, seq: 0 } });
		await cache.clear();
		expect(await cache.page(EVERYTHING, null, 50)).toEqual({ messages: [], floor: null });
		expect(await cache.open('a1')).toBeNull();
	});

	test('destroying leaves nothing for the next opening', async () => {
		const cache = await make();
		await cache.open('a1');
		await cache.write({ page: [message(1)], cursor: 1, floor: { filter: EVERYTHING, seq: 0 } });
		await cache.destroy();
		expect(await cache.open('a1')).toBeNull();
		expect(await cache.get(['m1'])).toEqual([]);
	});
}
