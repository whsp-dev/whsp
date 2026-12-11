import { expect, test } from 'vitest';
import { ApiError } from '$lib/api/client';
import { generateTopicKeyPair } from '$lib/crypto';
import { Feed } from './feed.svelte';
import { bodies, relayWith, shown, topic } from './feedTestSupport';
import { PAGE_SIZE } from './inbox.svelte';
import { harness, idle, messageEvent } from './inboxTestSupport';

// Searching the list: over what's open, then on through older pages, holding only the matches.

/** Waits for the search to end, or to have nothing left to do. */
async function searched(feed: Feed): Promise<void> {
	await idle();
	await feed.settled();
	await idle();
}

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

test('a new query lets go of what only the old one held', async () => {
	const keys = await generateTopicKeyPair();
	const { feed } = await shown(await relayWith(200, keys), [keys]);
	feed.setQuery('n');
	await searched(feed);
	expect(feed.opened.size).toBe(200);
	feed.setQuery('nothing');
	feed.stopSearch();
	await searched(feed);
	expect(feed.opened.size).toBe(PAGE_SIZE);
});

test('only what the search has looked at counts as searched', async () => {
	const keys = await generateTopicKeyPair();
	const { feed } = await shown(await relayWith(200, keys), [keys]);
	await feed.loadOlder();
	await feed.loadOlder();
	for (const page of feed.pages.slice(1)) feed.release(page.key);
	feed.setQuery('n');
	expect(feed.search).toMatchObject({ state: 'running', searched: PAGE_SIZE });
	expect(feed.search.oldestMs).toBe(feed.pages[0]?.entries.at(-1)?.createdAtMs);
});

test('a search starts from the top of the list even when its newest pages were released', async () => {
	const keys = await generateTopicKeyPair();
	const { feed } = await shown(await relayWith(150, keys), [keys]);
	await feed.loadOlder();
	await feed.loadOlder();
	const newest = feed.pages[0];
	if (newest === undefined) throw new Error('no page');
	feed.release(newest.key);
	feed.setQuery('n');
	expect(feed.search.searched).toBe(0);
	expect(feed.matched.size).toBe(0);
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'done', searched: 150 });
	expect(feed.matched.size).toBe(150);
});

test('the searched number follows messages that arrive and leave', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(20, keys);
	const { feed, last } = await shown(relay, [keys]);
	feed.setQuery('n');
	await searched(feed);
	last().event(messageEvent(await relay.publish(keys, { body: 'new' })));
	await searched(feed);
	expect(feed.matched.size).toBe(21);
	expect(feed.search).toMatchObject({ state: 'done', searched: 21 });
	last().event(relay.remove('m1'));
	await searched(feed);
	expect(feed.matched.size).toBe(20);
	expect(feed.search.searched).toBe(20);
});

test('a page that lands after the search stopped keeps only its matches open', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(200, keys);
	const { feed } = await shown(relay, [keys]);
	const release = relay.hold();
	feed.setQuery('#tenth');
	await idle();
	feed.stopSearch();
	release();
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'stopped', searched: 100 });
	expect(feed.matched.size).toBe(10);
	expect(feed.opened.size).toBe(PAGE_SIZE + 5);
});

test('a search stopped while the list reloads stays stopped', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(200, keys);
	const { feed } = await shown(relay, [keys]);
	feed.setQuery('n');
	feed.stopSearch();
	await searched(feed);
	const release = relay.hold();
	feed.setFilter({ topic: null, minPriority: 5 });
	await idle();
	expect(feed.search.state).toBe('running');
	feed.stopSearch();
	release();
	await searched(feed);
	expect(feed.search.state).toBe('stopped');
});

test('a search cleared while the list reloads is over', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(400, keys);
	const { feed } = await shown(relay, [keys]);
	feed.setQuery('n1');
	feed.stopSearch();
	await searched(feed);
	const release = relay.hold();
	feed.setFilter({ topic: null, minPriority: 5 });
	await idle();
	feed.setQuery('');
	release();
	await searched(feed);
	expect(feed.search.state).toBe('idle');
	expect(feed.matched.size).toBe(0);
	expect(feed.pages).toHaveLength(1);
});

test('a search whose first page fails stops and carries on when resumed', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(200, keys);
	const { feed } = await shown(relay, [keys]);
	feed.setQuery('n');
	feed.stopSearch();
	await searched(feed);
	relay.failNext = new ApiError(503, 'server_error', 'down');
	feed.setFilter({ topic: null, minPriority: 5 });
	await searched(feed);
	expect(feed.search.state).toBe('stopped');
	feed.resumeSearch();
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'done', searched: 50 });
	expect(feed.matched.size).toBe(50);
});

test('a search typed before the inbox is ready waits for it', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(120, keys);
	const h = harness(relay);
	const feed = new Feed(h.inbox);
	feed.start([topic(keys)]);
	feed.setQuery('n');
	await idle();
	expect(feed.search).toMatchObject({ state: 'running', searched: 0 });
	await h.connect('whsp_tok_x', 'acct-1', [keys.topicId]);
	await h.replay();
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'done', searched: 120 });
});

test('a muted topic is neither found nor counted until it is unmuted', async () => {
	const a = await generateTopicKeyPair();
	const b = await generateTopicKeyPair();
	const relay = await relayWith(120, a, b);
	const { feed, last } = await shown(relay, [a, b]);
	feed.setTopics([topic(a), topic(b, true)]);
	feed.setQuery('n');
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'done', searched: 60 });
	expect(feed.matched.size).toBe(60);
	last().event(messageEvent(await relay.publish(b, { body: 'new' })));
	await searched(feed);
	expect(feed.matched.size).toBe(60);

	feed.setTopics([topic(a), topic(b)]);
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'done', searched: 121 });
	expect(feed.matched.size).toBe(121);

	// Muted again, its matches go and their plaintext with them; the search doesn't start over.
	feed.setTopics([topic(a), topic(b, true)]);
	expect(feed.search.state).toBe('done');
	expect(feed.matched.size).toBe(60);
	const open = feed.pages.filter((p) => p.open).flatMap((p) => p.entries.map((e) => e.id));
	expect([...feed.opened.keys()].every((id) => open.includes(id) || feed.matched.has(id))).toBe(true);
});

test('unmuting the topic picked does not start a stopped search again', async () => {
	const keys = await generateTopicKeyPair();
	const { feed } = await shown(await relayWith(200, keys), [keys]);
	feed.setTopics([topic(keys, true)]);
	feed.setFilter({ topic: keys.topicId, minPriority: 1 });
	await feed.settled();
	feed.setQuery('n');
	feed.stopSearch();
	await searched(feed);
	const matched = feed.matched.size;
	expect(matched).toBeLessThan(200);
	feed.setTopics([topic(keys)]);
	await searched(feed);
	expect(feed.search.state).toBe('stopped');
	expect(feed.matched.size).toBe(matched);
});

test('the same words typed differently do not start the search again', async () => {
	const keys = await generateTopicKeyPair();
	const { feed, opened } = await shown(await relayWith(120, keys), [keys]);
	feed.setQuery('n1');
	await searched(feed);
	const before = opened.count;
	feed.setQuery('N1 ');
	expect(feed.search.state).toBe('done');
	expect(feed.query).toBe('N1');
	await searched(feed);
	expect(opened.count).toBe(before);
});

test('a lone hash is no search', async () => {
	const keys = await generateTopicKeyPair();
	const { feed } = await shown(await relayWith(3, keys), [keys]);
	feed.setQuery('#');
	expect(feed.query).toBe('');
	expect(feed.search.state).toBe('idle');
	expect(bodies(feed)).toEqual(['n2', 'n1', 'n0']);
});

test('a message removed while its page opens again stays away', async () => {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(60, keys);
	let gate: Promise<void> | null = null;
	const { feed, last } = await shown(relay, [keys], () => gate);
	const page = feed.pages[0];
	if (page === undefined) throw new Error('no page');
	feed.release(page.key);
	let release: () => void = () => undefined;
	gate = new Promise((resolve) => (release = resolve));
	const restored = feed.restore(page.key);
	await idle();
	last().event(relay.remove('m60'));
	await idle();
	release();
	await restored;
	await searched(feed);
	expect(feed.opened.has('m60')).toBe(false);
	expect(bodies(feed)[0]).toBe('n58');
});

/** A relay with [count] messages, shown by a feed whose search pauses at [searchMatches]. */
async function pausing(count: number, searchMatches: number) {
	const keys = await generateTopicKeyPair();
	const relay = await relayWith(count, keys);
	return { keys, ...(await shown(relay, [keys], undefined, searchMatches)) };
}

test('a search that finds a lot pauses and goes on only when asked', async () => {
	const { feed, relay } = await pausing(300, 60);
	feed.setQuery('n');
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'paused', searched: 100 });
	expect(feed.matched.size).toBe(100);
	expect(feed.more).toBe(true);
	const asked = relay.asked.length;
	await searched(feed);
	expect(relay.asked).toHaveLength(asked);

	// As many again from there, not from the start.
	feed.resumeSearch();
	feed.resumeSearch();
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'paused', searched: 200 });
	expect(feed.matched.size).toBe(200);
	feed.resumeSearch();
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'done', searched: 300 });
});

test('a search that finds its last match at the limit is done', async () => {
	const { feed } = await pausing(100, 100);
	feed.setQuery('n');
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'done', searched: 100 });
});

test('a search pauses among released pages too and says how far it got', async () => {
	const { feed } = await pausing(200, 60);
	for (let i = 0; i < 3; i++) await feed.loadOlder();
	for (const page of feed.pages) feed.release(page.key);
	feed.setQuery('n');
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'paused', searched: 100 });
	expect(feed.opened.size).toBe(100);
});

test('a paused search takes messages in and lets them go without going on', async () => {
	const { feed, relay, keys, last } = await pausing(200, 60);
	feed.setQuery('n');
	await searched(feed);
	last().event(messageEvent(await relay.publish(keys, { body: 'new' })));
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'paused', searched: 101 });
	for (let i = 190; i <= 201; i++) last().event(relay.remove(`m${String(i)}`));
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'paused', searched: 89 });
	expect(feed.matched.size).toBe(89);
});

test('a new query and a new filter start with a whole allowance', async () => {
	const { feed } = await pausing(400, 60);
	feed.setQuery('n');
	await searched(feed);
	feed.resumeSearch();
	await searched(feed);
	expect(feed.matched.size).toBe(200);
	feed.setQuery('n3');
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'paused', searched: 100 });
	expect(feed.opened.size).toBeLessThanOrEqual(100);
	feed.setFilter({ topic: null, minPriority: 5 });
	await searched(feed);
	// The 25 of priority 5 that say n3, of 100: under the limit, so it ends.
	expect(feed.search).toMatchObject({ state: 'done', searched: 100 });
	feed.setQuery('n');
	await searched(feed);
	feed.setFilter({ topic: null, minPriority: 1 });
	await searched(feed);
	feed.resumeSearch();
	await searched(feed);
	expect(feed.matched.size).toBe(200);
	feed.setFilter({ topic: null, minPriority: 2 });
	await searched(feed);
	expect(feed.search).toMatchObject({ state: 'paused', searched: 100 });
});
