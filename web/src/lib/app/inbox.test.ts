import { WHSP_CLIENT } from '$lib/api/client';
import { expect, test } from 'vitest';
import { ApiError } from '$lib/api/client';
import { generateTopicKeyPair } from '$lib/crypto';
import { EVERYTHING, MemoryCache } from './cache';
import { PAGE_SIZE, type InboxEvent } from './inbox.svelte';
import { FakeRelay, harness, idle, messageEvent } from './inboxTestSupport';

// The inbox against a fake relay: history pages as the server answers them and the account socket played frame by frame. The
// inbox only ever moves ciphertext: it writes what the relay sends to the cache and tells the lists, which open it.

function heard(events: InboxEvent[]) {
	return events.map((e) =>
		e.type === 'added'
			? `added ${e.messages.map((m) => m.id).join(' ')}`
			: e.type === 'removed'
				? `removed ${[...e.ids].join(' ')}${[...e.topics.keys()].map((t) => ` topic ${t}`).join('')}`
				: 'reset'
	);
}

test('a first start reads only the newest page then follows the account from its cursor', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	for (let i = 0; i < PAGE_SIZE + 10; i++) await relay.publish(keys, { body: `n${String(i)}` });
	const { inbox, connect, cache } = harness(relay);
	const events: InboxEvent[] = [];
	inbox.listen((e) => events.push(e));

	const socket = await connect('whsp_tok_x', 'acct-1', [keys.topicId]);
	expect(relay.asked).toEqual([{ before: null, limit: PAGE_SIZE, topic: null, minPriority: 1 }]);
	expect(socket.sent).toEqual([{ type: 'subscribe', token: 'whsp_tok_x', since: relay.seq, client: WHSP_CLIENT }]);
	expect(inbox.ready).toBe(true);
	expect(heard(events)).toEqual(['reset']);
	// The newest page is cached and known to be complete down to its oldest message; nothing older was fetched.
	const page = await cache.page(EVERYTHING, null, 100);
	expect(page.messages).toHaveLength(PAGE_SIZE);
	expect(page.floor).toBe(11);
	expect(await cache.open('acct-1')).toBe(relay.seq);
});

test('a start with a cache asks the server for nothing and follows from the saved cursor', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	await relay.publish(keys, { body: 'stored' });
	const cache = new MemoryCache();
	const first = harness(relay, cache);
	await first.connect();
	await first.replay();
	first.inbox.stop();

	await relay.publish(keys, { body: 'while away' });
	const again = harness(relay, cache);
	const socket = await again.connect();
	expect(relay.asked).toHaveLength(1);
	expect(socket.sent).toEqual([{ type: 'subscribe', token: 'whsp_tok_x', since: 1, client: WHSP_CLIENT }]);
});

test('the replay is cached with its cursor and told at synced and live changes one by one', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	const kept = await relay.publish(keys, { body: 'kept' });
	const doomed = await relay.publish(keys, { body: 'doomed' });
	const { inbox, connect, replay, cache, last } = harness(relay);
	await connect();
	const events: InboxEvent[] = [];
	inbox.listen((e) => events.push(e));

	const later = await relay.publish(keys, { body: 'later' });
	await replay(messageEvent(later), relay.remove(doomed.id));
	expect(heard(events)).toEqual([`removed ${doomed.id}`, `added ${later.id}`]);
	expect(inbox.loaded).toBe(true);
	expect(await cache.open('acct-1')).toBe(relay.seq);
	expect((await cache.page(EVERYTHING, null, 50)).messages.map((m) => m.id)).toEqual([later.id, kept.id]);

	const live = await relay.publish(keys, { body: 'live' });
	last().event(messageEvent(live));
	await inbox.settled();
	expect(heard(events).at(-1)).toBe(`added ${live.id}`);
	expect(await cache.open('acct-1')).toBe(live.seq);
});

test('only what arrives after the first replay is new and looking at the inbox clears it', async () => {
	const keys = await generateTopicKeyPair();
	const { inbox, relay, connect, replay, last, waits } = harness();
	await connect();
	const replayed = await relay.publish(keys, { body: 'stored while closed' });
	await replay(messageEvent(replayed));
	expect(inbox.unseen.size).toBe(0);

	const live = await relay.publish(keys, { body: 'live' });
	last().event(messageEvent(live));
	await inbox.settled();
	expect([...inbox.unseen]).toEqual([[live.id, keys.topicId]]);

	// A reconnect's replay arrived while it was down: new too. A removal takes one back out.
	last().handlers.close(1006, '');
	const meanwhile = await relay.publish(keys, { body: 'meanwhile' });
	waits[0]?.run();
	last().handlers.open();
	await replay(messageEvent(meanwhile), relay.remove(live.id));
	expect([...inbox.unseen.keys()]).toEqual([meanwhile.id]);
	inbox.markSeen();
	expect(inbox.unseen.size).toBe(0);
});

test('a dropped connection waits longer each time and resumes from the cursor', async () => {
	const keys = await generateTopicKeyPair();
	const { inbox, relay, connect, replay, last, waits, sockets } = harness();
	await connect();
	const one = await relay.publish(keys, { body: 'one' });
	await replay(messageEvent(one));

	last().handlers.close(1006, '');
	expect(inbox.status).toBe('reconnecting');
	waits[0]?.run();
	last().handlers.close(1006, '');
	waits[1]?.run();
	expect(waits.map((w) => w.ms)).toEqual([1000, 2000]);
	last().handlers.open();
	expect(last().sent).toEqual([{ type: 'subscribe', token: 'whsp_tok_x', since: one.seq, client: WHSP_CLIENT }]);
	await replay();
	expect(inbox.status).toBe('live');
	expect(sockets).toHaveLength(3);
	// A sync resets the wait.
	last().handlers.close(1006, '');
	expect(waits.map((w) => w.ms)).toEqual([1000, 2000, 1000]);
});

test('retry now skips the wait and waking checks a quiet connection', async () => {
	const { inbox, connect, last, waits, sockets, clock, pendingBeats } = harness();
	await connect();
	clock.now = 9_999;
	inbox.wake();
	expect(last().sent.map((f) => (f as { type: string }).type)).toEqual(['subscribe']);
	clock.now = 10_000;
	inbox.wake();
	expect(last().sent.at(-1)).toEqual({ type: 'ping' });
	expect(pendingBeats()).toEqual([30_000, 10_000]);

	last().handlers.close(1006, '');
	inbox.retryNow();
	expect(waits[0]?.cancelled).toBe(true);
	expect(sockets).toHaveLength(2);
});

test('a connection that stops answering the heartbeat is dropped and reconnected from its cursor', async () => {
	const keys = await generateTopicKeyPair();
	const { inbox, relay, connect, replay, last, waits, beat, pendingBeats } = harness();
	await connect();
	await replay();
	expect(pendingBeats()).toEqual([30_000]);

	beat(30_000);
	expect(last().sent.at(-1)).toEqual({ type: 'ping' });
	last().event({ type: 'pong' });
	expect(pendingBeats()).toEqual([30_000]);

	const quiet = last();
	beat(30_000);
	beat(10_000);
	expect(quiet.closed).toBe(true);
	expect(inbox.status).toBe('reconnecting');
	// What the dead connection still says is ignored: the next one replays it.
	quiet.event(messageEvent(await relay.publish(keys, { body: 'late' })));
	await inbox.settled();
	waits[0]?.run();
	last().handlers.open();
	expect(last().sent).toEqual([{ type: 'subscribe', token: 'whsp_tok_x', since: 0, client: WHSP_CLIENT }]);
});

test('an expired cursor drops the cache and starts over from the newest page', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	const old = await relay.publish(keys, { body: 'old' });
	const { inbox, connect, replay, last, cache, sockets } = harness(relay);
	await connect();
	await replay();
	const events: InboxEvent[] = [];
	inbox.listen((e) => events.push(e));

	relay.remove(old.id);
	const fresh = await relay.publish(keys, { body: 'fresh' });
	last().handlers.close(1008, 'cursor_expired');
	await idle();
	expect(relay.asked).toHaveLength(2);
	expect(heard(events)).toEqual(['reset']);
	expect((await cache.page(EVERYTHING, null, 50)).messages.map((m) => m.id)).toEqual([fresh.id]);
	expect(sockets).toHaveLength(2);
	last().handlers.open();
	expect(last().sent).toEqual([{ type: 'subscribe', token: 'whsp_tok_x', since: relay.seq, client: WHSP_CLIENT }]);
});

test('a relay that wants a newer page asks for a reload and stops retrying', async () => {
	const old = harness();
	await old.connect();
	old.last().handlers.close(1008, 'update_required');
	expect(old.outdated()).toBe(1);
	expect(old.inbox.status).toBe('failed');
	expect(old.waits).toEqual([]);
});

test('a refused token ends the session and a refused frame stops retrying', async () => {
	const ended = harness();
	await ended.connect();
	ended.last().handlers.close(1008, 'invalid_token');
	expect(ended.ended()).toBe(1);
	expect(ended.inbox.status).toBe('idle');
	expect(ended.waits).toEqual([]);

	const refused = harness();
	await refused.connect();
	refused.last().handlers.close(1008, 'bad_request');
	expect(refused.inbox.status).toBe('failed');
	expect(refused.inbox.failure).toBe('bad_request');
	expect(refused.waits).toEqual([]);
});

test('a first page refused for the token ends the session and one that fails is tried again', async () => {
	const relay = new FakeRelay();
	relay.failNext = new ApiError(401, 'invalid_token', 'gone');
	const ended = harness(relay);
	ended.inbox.start('whsp_tok_x', 'acct-1', []);
	await idle();
	expect(ended.ended()).toBe(1);

	const flaky = new FakeRelay();
	flaky.failNext = new ApiError(0, 'unreachable', 'down');
	const retried = harness(flaky);
	retried.inbox.start('whsp_tok_x', 'acct-1', []);
	await idle();
	expect(retried.inbox.status).toBe('reconnecting');
	expect(retried.sockets).toHaveLength(0);
	retried.waits[0]?.run();
	await idle();
	expect(retried.sockets).toHaveLength(1);
	expect(flaky.asked).toHaveLength(2);
});

test('a topic that leaves the account is told of for the session to check and its messages go', async () => {
	const keys = await generateTopicKeyPair();
	const { inbox, relay, connect, replay, last, suspected } = harness();
	await connect('whsp_tok_x', 'acct-1', [keys.topicId, 'other']);
	const one = await relay.publish(keys, { body: 'one' });
	await replay(messageEvent(one));
	const events: InboxEvent[] = [];
	inbox.listen((e) => events.push(e));

	// One change at a time, each told as it's applied; the session decides which the vault still holds.
	last().event({ type: 'topic_removed', topic_id: keys.topicId, seq: ++relay.seq });
	last().event({ type: 'topic_removed', topic_id: 'not-in-the-vault', seq: ++relay.seq });
	await inbox.settled();
	expect(suspected).toEqual([[keys.topicId], ['not-in-the-vault']]);
	expect(heard(events)).toEqual([`removed  topic ${keys.topicId}`, 'removed  topic not-in-the-vault']);
	expect(inbox.isGone(one.id, one.topic_id, one.seq)).toBe(true);
});

test('an expired cursor tells that the inbox started over', async () => {
	const { inbox, connect, last, startedOver } = harness();
	await connect();
	last().handlers.close(1008, 'cursor_expired');
	await inbox.settled();
	expect(startedOver()).toBe(1);
});

test('a message of a topic the vault lacks asks for the vault once per topic until the connection drops', async () => {
	const known = await generateTopicKeyPair();
	const made = await generateTopicKeyPair();
	const later = await generateTopicKeyPair();
	const { inbox, relay, connect, replay, last, waits, unknownTopics } = harness();
	await connect('whsp_tok_x', 'acct-1', [known.topicId]);
	// The replay brings a topic made on another device, twice: one ask for it, none for the topic the vault has.
	await replay(
		messageEvent(await relay.publish(known, { body: 'known' })),
		messageEvent(await relay.publish(made, { body: 'first' })),
		messageEvent(await relay.publish(made, { body: 'second' }))
	);
	expect(unknownTopics).toEqual([[made.topicId]]);

	// A topic the vault still lacks isn't asked for again; another one is, live.
	last().event(messageEvent(await relay.publish(made, { body: 'third' })));
	last().event(messageEvent(await relay.publish(later, { body: 'live' })));
	await inbox.settled();
	expect(unknownTopics).toEqual([[made.topicId], [later.topicId]]);

	// Once the vault has it, its messages are the vault's.
	inbox.setTopics([known.topicId, made.topicId, later.topicId]);
	last().event(messageEvent(await relay.publish(made, { body: 'fourth' })));
	await inbox.settled();
	expect(unknownTopics).toHaveLength(2);

	// A fetch that failed left a topic unknown: after a reconnect, its next message asks again.
	inbox.setTopics([known.topicId, made.topicId]);
	last().handlers.close(1006, '');
	waits[0]?.run();
	last().handlers.open();
	await replay(messageEvent(await relay.publish(later, { body: 'after a drop' })));
	expect(unknownTopics).toEqual([[made.topicId], [later.topicId], [later.topicId]]);

	// So does a lock.
	inbox.stop();
	await connect('whsp_tok_y', 'acct-1', [known.topicId]);
	await replay(messageEvent(await relay.publish(later, { body: 'after the lock' })));
	expect(unknownTopics).toEqual([[made.topicId], [later.topicId], [later.topicId], [later.topicId]]);
});

test('a history page with a topic the vault lacks asks for the vault too', async () => {
	const known = await generateTopicKeyPair();
	const made = await generateTopicKeyPair();
	const relay = new FakeRelay();
	await relay.publish(made, { body: 'before the cache' });
	// More than a page, so the older one comes from the server when the reader gets there.
	for (let i = 0; i < PAGE_SIZE; i++) await relay.publish(known, { body: `n${String(i)}` });
	const { inbox, connect, replay, unknownTopics } = harness(relay);
	await connect('whsp_tok_x', 'acct-1', [known.topicId]);
	await replay();
	expect(unknownTopics).toEqual([]);

	const first = await inbox.page(EVERYTHING, null);
	expect(unknownTopics).toEqual([]);
	const older = await inbox.page(EVERYTHING, first.messages.at(-1)?.seq ?? null);
	expect(older.messages.map((m) => m.topic_id)).toEqual([made.topicId]);
	expect(unknownTopics).toEqual([[made.topicId]]);
});

test('the first page of an empty cache asks for the vault once for a topic it lacks', async () => {
	const known = await generateTopicKeyPair();
	const made = await generateTopicKeyPair();
	const relay = new FakeRelay();
	await relay.publish(made, { body: 'made elsewhere' });
	await relay.publish(known, { body: 'known' });
	const { connect, replay, unknownTopics } = harness(relay);
	await connect('whsp_tok_x', 'acct-1', [known.topicId]);
	expect(unknownTopics).toEqual([[made.topicId]]);
	// The replay right after brings it again: still one ask.
	await replay(messageEvent(await relay.publish(made, { body: 'live' })));
	expect(unknownTopics).toEqual([[made.topicId]]);
});

test('a topic page the server refuses as unknown tells of the topic for the session to check', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	// More than a page, so the cache isn't the whole history and the topic's page goes to the server.
	for (let i = 0; i < PAGE_SIZE + 5; i++) await relay.publish(keys, { body: `n${String(i)}` });
	const { inbox, connect, suspected } = harness(relay);
	await connect('whsp_tok_x', 'acct-1', ['gone-elsewhere']);
	relay.failNext = new ApiError(404, 'unknown_topic', 'no such topic');
	const refused = await inbox.page({ topic: 'gone-elsewhere', minPriority: 1 }, null).catch((e: unknown) => e);
	expect((refused as ApiError).code).toBe('unknown_topic');
	expect(suspected).toEqual([['gone-elsewhere']]);
});

test('a page comes from the cache then from the server below what is known and is cached for next time', async () => {
	const a = await generateTopicKeyPair();
	const b = await generateTopicKeyPair();
	const relay = new FakeRelay();
	for (let i = 0; i < 120; i++) await relay.publish(i % 2 === 0 ? a : b, { body: `n${String(i)}` });
	const { inbox, connect } = harness(relay);
	await connect();

	const first = await inbox.page(EVERYTHING, null);
	expect(first.messages.map((m) => m.seq)).toEqual(range(120, 71));
	expect(first.more).toBe(true);
	expect(relay.asked).toHaveLength(1);

	const second = await inbox.page(EVERYTHING, 71);
	expect(second.messages.map((m) => m.seq)).toEqual(range(70, 21));
	expect(relay.asked.at(-1)).toEqual({ before: 71, limit: PAGE_SIZE, topic: null, minPriority: 1 });

	// Read once, it comes from the cache.
	await inbox.page(EVERYTHING, 71);
	expect(relay.asked).toHaveLength(2);

	const last = await inbox.page(EVERYTHING, 21);
	expect(last.messages.map((m) => m.seq)).toEqual(range(20, 1));
	expect(last.more).toBe(false);
	expect(await inbox.page(EVERYTHING, 1)).toEqual({ messages: [], more: false });
	expect(relay.asked).toHaveLength(3);
});

test('a filtered page uses what is cached for it then asks the server with the filter', async () => {
	const a = await generateTopicKeyPair();
	const b = await generateTopicKeyPair();
	const relay = new FakeRelay();
	for (let i = 0; i < 120; i++)
		await relay.publish(i % 2 === 0 ? a : b, { body: `n${String(i)}` }, i % 3 === 0 ? 5 : 2);
	const { inbox, connect } = harness(relay);
	await connect();

	const onlyA = { topic: a.topicId, minPriority: 1 };
	const page = await inbox.page(onlyA, null);
	// The 25 of the newest page that are a's, then the 35 a's from the server below it.
	expect(page.messages).toHaveLength(60);
	expect(page.messages.every((m) => m.topic_id === a.topicId)).toBe(true);
	expect(relay.asked.at(-1)).toEqual({ before: 71, limit: PAGE_SIZE, topic: a.topicId, minPriority: 1 });
	expect(page.more).toBe(false);

	const urgent = { topic: null, minPriority: 5 };
	const high = await inbox.page(urgent, null);
	expect(high.messages.every((m) => m.priority === 5)).toBe(true);
	expect(relay.asked.at(-1)).toEqual({ before: 71, limit: PAGE_SIZE, topic: null, minPriority: 5 });
	expect(high.messages).toHaveLength(40);
});

test('a history page never brings back a message removed while it was on its way', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	for (let i = 0; i < 60; i++) await relay.publish(keys, { body: `n${String(i)}` });
	const { inbox, connect, replay, cache, last } = harness(relay);
	await connect();
	await replay();

	// The page is read on the server before the removal, and arrives after it.
	const release = relay.hold();
	const pending = inbox.page(EVERYTHING, 11);
	await idle();
	last().event(relay.remove('m3'));
	await inbox.settled();
	release();
	const page = await pending;
	expect(page.messages.map((m) => m.id)).toEqual(['m10', 'm9', 'm8', 'm7', 'm6', 'm5', 'm4', 'm2', 'm1']);
	expect(await cache.get(['m3'])).toEqual([]);
});

test('a message the relay says is gone outside the connection is removed and told', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	const one = await relay.publish(keys, { body: 'one' });
	const { inbox, connect, cache } = harness(relay);
	await connect();
	const events: InboxEvent[] = [];
	inbox.listen((e) => events.push(e));
	inbox.gone(keys.topicId, one.id);
	await inbox.settled();
	expect(heard(events)).toEqual([`removed ${one.id}`]);
	expect(await cache.get([one.id])).toEqual([]);
});

test('forgetting stops and deletes the cache', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	await relay.publish(keys, { body: 'kept' });
	const { inbox, connect, cache, last } = harness(relay);
	await connect();
	await inbox.forget();
	expect(last().closed).toBe(true);
	expect(inbox.status).toBe('idle');
	expect(await cache.open('acct-1')).toBeNull();
});

function range(from: number, to: number): number[] {
	return Array.from({ length: from - to + 1 }, (_, i) => from - i);
}
