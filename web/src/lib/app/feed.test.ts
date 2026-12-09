import { expect, test } from 'vitest';
import { ApiError } from '$lib/api/client';
import { generateTopicKeyPair, open, type TopicKeyPair } from '$lib/crypto';
import { Feed, type FeedTopic } from './feed.svelte';
import { PAGE_SIZE } from './inbox.svelte';
import { FakeRelay, harness, idle, messageEvent } from './inboxTestSupport';

// The list on screen against a fake relay, with the real crypto counted as it opens each message: a page at a time, never
// everything at once.

const topic = (keys: TopicKeyPair): FeedTopic => ({ topic_id: keys.topicId, private_key: keys.privateKey });

/** A relay holding [count] messages `n0` (oldest) to `n<count - 1>`, spread over [keys] in turn. */
async function relayWith(count: number, ...keys: TopicKeyPair[]): Promise<FakeRelay> {
	const relay = new FakeRelay();
	for (let i = 0; i < count; i++) {
		const k = keys[i % keys.length];
		if (k === undefined) throw new Error('no keys');
		await relay.publish(k, { body: `n${String(i)}`, tags: i % 10 === 0 ? ['tenth'] : [] }, i % 4 === 0 ? 5 : 3);
	}
	return relay;
}

/** A started inbox on [relay] and a feed on it whose openings are counted. */
async function shown(relay: FakeRelay, topics: readonly TopicKeyPair[]) {
	const h = harness(relay);
	await h.connect(
		'whsp_tok_x',
		'acct-1',
		topics.map((k) => k.topicId)
	);
	await h.replay();
	const opened = { count: 0 };
	const feed = new Feed(h.inbox, {
		openMessage: (key, topicId, ciphertext) => {
			opened.count++;
			return open(key, topicId, ciphertext);
		}
	});
	feed.start(topics.map(topic));
	await feed.settled();
	return { ...h, feed, opened };
}

function bodies(feed: Feed): string[] {
	return feed.pages.flatMap((p) => p.entries.map((e) => feed.opened.get(e.id)?.payload.body ?? '?'));
}

test('unlocking opens only the newest page from the cache', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(120, keys);
	const { feed, opened } = await shown(relay, [keys]);
	expect(feed.ready).toBe(true);
	expect(opened.count).toBe(PAGE_SIZE);
	expect(feed.pages).toHaveLength(1);
	expect(bodies(feed).slice(0, 2)).toEqual(['n119', 'n118']);
	expect(feed.more).toBe(true);
	// The newest page came with the cursor; nothing more was asked of the server.
	expect(relay.asked).toHaveLength(1);
});

test('older pages open as asked and the end of the history says so', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(120, keys);
	const { feed, opened } = await shown(relay, [keys]);
	await feed.loadOlder();
	expect(opened.count).toBe(100);
	expect(feed.announcement).toBe('50 older messages added.');
	await feed.loadOlder();
	expect(opened.count).toBe(120);
	expect(feed.pages.map((p) => p.entries.length)).toEqual([50, 50, 20]);
	expect(feed.announcement).toBe('20 older messages added.');
	expect(feed.more).toBe(false);
	expect(bodies(feed).at(-1)).toBe('n0');
	// At the end, asking again does nothing.
	await feed.loadOlder();
	expect(relay.asked).toHaveLength(3);
});

test('a page that fails to load is tried again when asked again', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(60, keys);
	const { feed } = await shown(relay, [keys]);
	relay.failNext = new ApiError(0, 'unreachable', 'down');
	await feed.loadOlder();
	expect(feed.older).toBe('failed');
	expect((feed.olderError as ApiError).code).toBe('unreachable');
	expect(feed.more).toBe(true);
	await feed.loadOlder();
	expect(feed.older).toBe('idle');
	expect(bodies(feed)).toHaveLength(60);
});

test('a live message opens only itself and goes on top', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(60, keys);
	const { feed, opened, last, inbox } = await shown(relay, [keys]);
	last().event(messageEvent(await relay.publish(keys, { body: 'live' })));
	await inbox.settled();
	await feed.settled();
	expect(opened.count).toBe(PAGE_SIZE + 1);
	expect(bodies(feed).slice(0, 2)).toEqual(['live', 'n59']);
});

test('more than a page arriving at once opens only the newest page again', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(10, keys);
	const { feed, opened, inbox, last, waits, replay } = await shown(relay, [keys]);
	expect(opened.count).toBe(10);
	last().handlers.close(1006, '');
	const burst = [];
	for (let i = 0; i < 70; i++) burst.push(messageEvent(await relay.publish(keys, { body: `b${String(i)}` })));
	waits[0]?.run();
	last().handlers.open();
	await replay(...burst);
	await inbox.settled();
	await feed.settled();
	expect(opened.count).toBe(10 + PAGE_SIZE);
	expect(bodies(feed)[0]).toBe('b69');
	expect(feed.more).toBe(true);
});

test('removals take messages and topics out of the list', async () => {
	const a = await generateTopicKeyPair();
	const b = await generateTopicKeyPair();
	const relay = await relayWith(6, a, b);
	const { feed, last, inbox } = await shown(relay, [a, b]);
	expect(bodies(feed)).toEqual(['n5', 'n4', 'n3', 'n2', 'n1', 'n0']);
	last().event(relay.remove('m5'));
	last().event({ type: 'topic_removed', topic_id: b.topicId, seq: ++relay.seq });
	await inbox.settled();
	// m5 is n4; b held the odd ones.
	expect(bodies(feed)).toEqual(['n2', 'n0']);
	expect(feed.opened.size).toBe(2);
	inbox.gone(a.topicId, 'm3');
	expect(bodies(feed)).toEqual(['n0']);
});

test('a kept message leaves only once it is let go', async () => {
	const a = await generateTopicKeyPair();
	const relay = await relayWith(3, a);
	const { feed, last, inbox } = await shown(relay, [a]);
	feed.keep('m2');
	last().event(relay.remove('m2'));
	last().event(relay.remove('m1'));
	await inbox.settled();
	// m2 is n1, kept; m1 is n0, gone at once.
	expect(bodies(feed)).toEqual(['n2', 'n1']);
	feed.letGo();
	expect(bodies(feed)).toEqual(['n2']);
	expect(feed.opened.size).toBe(1);
});

test('letting go a kept message nobody removed leaves it in the list', async () => {
	const a = await generateTopicKeyPair();
	const relay = await relayWith(2, a);
	const { feed } = await shown(relay, [a]);
	feed.keep('m1');
	feed.letGo();
	expect(bodies(feed)).toEqual(['n1', 'n0']);
});

test('topic and priority filters page through the server’s filters', async () => {
	const a = await generateTopicKeyPair();
	const b = await generateTopicKeyPair();
	const relay = await relayWith(200, a, b);
	const { feed, opened } = await shown(relay, [a, b]);
	feed.setFilter({ topic: b.topicId, minPriority: 1 });
	await feed.settled();
	// b's 25 among the cached newest page, then b's from the server below it.
	expect(relay.asked.at(-1)).toMatchObject({ topic: b.topicId, minPriority: 1, before: 151 });
	expect(bodies(feed)).toHaveLength(75);
	expect(bodies(feed).every((body) => Number(body.slice(1)) % 2 === 1)).toBe(true);
	const before = opened.count;

	feed.setFilter({ topic: null, minPriority: 5 });
	await feed.settled();
	expect(relay.asked.at(-1)).toMatchObject({ topic: null, minPriority: 5 });
	expect(bodies(feed).every((body) => Number(body.slice(1)) % 4 === 0)).toBe(true);
	expect(opened.count - before).toBe(bodies(feed).length);
});

test('a released page drops its plaintext and is opened again from the cache', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(100, keys);
	const { feed, opened } = await shown(relay, [keys]);
	await feed.loadOlder();
	const [newest] = feed.pages;
	if (newest === undefined) throw new Error('no page');
	feed.release(newest.key);
	expect(feed.pages[0]?.open).toBe(false);
	expect(feed.opened.size).toBe(PAGE_SIZE);
	expect(feed.pages[0]?.entries).toHaveLength(PAGE_SIZE);

	await feed.restore(newest.key);
	expect(feed.pages[0]?.open).toBe(true);
	expect(feed.opened.size).toBe(100);
	expect(opened.count).toBe(150);
	expect(relay.asked).toHaveLength(2);
});

test('a search shows the loaded matches at once then carries on through older pages to the end', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(130, keys);
	const { feed } = await shown(relay, [keys]);
	feed.setQuery('#tenth');
	// n120 and n130 are among the 50 newest: shown before anything older is read.
	expect([...feed.matched].map((id) => feed.opened.get(id)?.payload.body)).toEqual([
		'n120',
		'n110',
		'n100',
		'n90',
		'n80'
	]);
	expect(feed.search.state).toBe('running');
	await idle();
	await feed.settled();
	expect(feed.search).toMatchObject({ state: 'done', searched: 130 });
	expect(feed.matched.size).toBe(13);
	// The pages the search read beyond the first keep only their matches open.
	expect(feed.pages.map((p) => p.open)).toEqual([true, false, false]);
	expect(feed.opened.size).toBe(PAGE_SIZE + 8);

	feed.setQuery('');
	expect(feed.search.state).toBe('idle');
	expect(feed.matched.size).toBe(0);
	expect(feed.opened.size).toBe(PAGE_SIZE);
});

test('a stopped search keeps what it found and carries on when resumed', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(200, keys);
	const { feed } = await shown(relay, [keys]);
	const release = relay.hold();
	feed.setQuery('n1');
	await idle();
	feed.stopSearch();
	release();
	await idle();
	await feed.settled();
	expect(feed.search.state).toBe('stopped');
	const found = feed.matched.size;
	expect(found).toBeGreaterThan(0);

	feed.resumeSearch();
	await idle();
	await feed.settled();
	expect(feed.search).toMatchObject({ state: 'done', searched: 200 });
	expect(feed.matched.size).toBeGreaterThan(found);
});

test('a search looks inside pages that were released too', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(100, keys);
	const { feed } = await shown(relay, [keys]);
	await feed.loadOlder();
	const older = feed.pages[1];
	if (older === undefined) throw new Error('no page');
	feed.release(older.key);
	feed.setQuery('n10');
	await idle();
	await feed.settled();
	expect([...feed.matched].map((id) => feed.opened.get(id)?.payload.body).sort()).toEqual(['n10']);
	expect(feed.pages[1]?.open).toBe(false);
});

test('messages of a topic the vault does not have show once it does', async () => {
	const a = await generateTopicKeyPair();
	const b = await generateTopicKeyPair();
	const relay = await relayWith(4, a, b);
	const { feed } = await shown(relay, [a]);
	expect(bodies(feed)).toEqual(['n2', 'n0']);
	feed.setTopics([topic(a), topic(b)]);
	await feed.settled();
	expect(bodies(feed)).toEqual(['n3', 'n2', 'n1', 'n0']);
});

test('an expired cursor reads the list again from the newest page', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(3, keys);
	const { feed, last } = await shown(relay, [keys]);
	relay.remove('m1');
	await relay.publish(keys, { body: 'fresh' });
	last().handlers.close(1008, 'cursor_expired');
	await idle();
	await feed.settled();
	expect(bodies(feed)).toEqual(['fresh', 'n2', 'n1']);
});
