import { expect, test } from 'vitest';
import { ServerClock } from '$lib/api/serverClock';
import { generateTopicKeyPair, open } from '$lib/crypto';
import { EVERYTHING, MemoryCache } from './cache';
import { Feed } from './feed.svelte';
import { EXPIRY_GRACE_MS, type InboxEvent } from './inbox.svelte';
import { FakeRelay, harness, idle, messageEvent, peek } from './inboxTestSupport';

// A message's time to live, kept by the inbox itself (docs/PROTOCOL.md §3, Sync, Expiry on the client): hidden from every list
// once it expires by the server's clock, deleted from the cache once the relay removes it or a day later, so a device clock set
// wrong can hide a message early but can't destroy one the relay still holds.

const HOUR = 60 * 60 * 1000;
const START = 1_800_000_000_000;

/** A device clock the test moves by hand, and the server's time as the inbox knows it from that. */
function clocks(deviceMs = START) {
	const device = { now: deviceMs };
	return { device, server: new ServerClock(() => device.now) };
}

/** The `Date` header of an answer the server sent at [ms]. */
const date = (ms: number) => new Date(ms).toUTCString();

const ids = (page: { messages: readonly { id: string }[] }) => page.messages.map((m) => m.id);

function removals(events: InboxEvent[]): string[] {
	return events.flatMap((e) => (e.type === 'removed' ? [[...e.ids].sort().join(' ')] : []));
}

test('an expired message leaves on time and is deleted a day later only while not connected', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	await relay.publish(keys, { body: 'one hour' }, 3, START + HOUR);
	await relay.publish(keys, { body: 'two hours' }, 3, START + 2 * HOUR);
	await relay.publish(keys, { body: 'no expiry' });
	const { device, server } = clocks();
	const { inbox, cache, connect, replay, beat, pendingBeats, last } = harness(relay, new MemoryCache(), server);
	const events: InboxEvent[] = [];
	inbox.listen((e) => events.push(e));
	await connect();
	await replay();
	expect(ids(await inbox.page(EVERYTHING, null))).toEqual(['m3', 'm2', 'm1']);
	// The timer waits for the first one due, not a fixed poll.
	expect(pendingBeats()).toContain(HOUR + 1);

	device.now = START + HOUR;
	beat(HOUR + 1);
	await inbox.settled();
	expect(removals(events)).toEqual(['m1']);
	expect(ids(await inbox.page(EVERYTHING, null))).toEqual(['m3', 'm2']);
	expect(pendingBeats()).toContain(HOUR + 1);
	// Hidden, but kept: the relay hasn't confirmed it's gone and the clock might be wrong.
	expect(ids({ messages: await cache.get(['m1']) })).toEqual(['m1']);
	expect(await inbox.read(['m1', 'm2'])).toHaveLength(1);

	device.now = START + HOUR + EXPIRY_GRACE_MS;
	inbox.wake();
	await inbox.settled();
	expect(removals(events)).toEqual(['m1', 'm2']);
	// Connected, the clock deletes nothing: the relay's removal is on its way, and the offset may be stale.
	expect(ids({ messages: await cache.get(['m1']) })).toEqual(['m1']);

	last().handlers.close(1006, '');
	expect(inbox.status).toBe('reconnecting');
	inbox.wake();
	await inbox.settled();
	expect(await cache.get(['m1'])).toEqual([]);
	expect(ids({ messages: await cache.get(['m2', 'm3']) }).sort()).toEqual(['m2', 'm3']);
});

test('what expired while the app was closed is pruned on start and never shown', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	await relay.publish(keys, { body: 'long gone' }, 3, START + HOUR);
	await relay.publish(keys, { body: 'just gone' }, 3, START + 3 * HOUR);
	await relay.publish(keys, { body: 'still here' }, 3, START + 48 * HOUR);
	const cache = new MemoryCache();
	const first = harness(relay, cache, clocks().server);
	await first.connect();
	await first.replay();
	first.inbox.stop();

	// The first expired over a day ago, the second only an hour ago.
	const { server } = clocks(START + 2 * HOUR + EXPIRY_GRACE_MS);
	const again = harness(relay, cache, server);
	const events: InboxEvent[] = [];
	again.inbox.listen((e) => events.push(e));
	await again.connect();
	expect(ids(await again.inbox.page(EVERYTHING, null))).toEqual(['m3']);
	expect(await peek(cache).get(['m1'])).toEqual([]);
	expect(ids({ messages: await peek(cache).get(['m2']) })).toEqual(['m2']);
	// Told once, together, before anything is shown.
	expect(removals(events)).toEqual(['m1 m2']);
});

test('expiry goes by the server clock when the device clock is wrong', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	await relay.publish(keys, { body: 'due in an hour' }, 3, START + HOUR);
	// The device runs two hours fast: by its own clock the message expired an hour ago.
	const fast = clocks(START + 2 * HOUR);
	fast.server.heard(date(START));
	const ahead = harness(relay, new MemoryCache(), fast.server);
	await ahead.connect();
	await ahead.replay();
	expect(ids(await ahead.inbox.page(EVERYTHING, null))).toEqual(['m1']);
	ahead.inbox.stop();

	// The device runs two hours slow: by its own clock the message has an hour left, but the server's has passed it.
	const slow = clocks(START - HOUR);
	slow.server.heard(date(START + HOUR + 1000));
	const behind = harness(relay, new MemoryCache(), slow.server);
	await behind.connect();
	await behind.replay();
	expect(ids(await behind.inbox.page(EVERYTHING, null))).toEqual([]);
});

test('a clock put forward offline hides messages early but deletes none within a day and the offset is kept', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	await relay.publish(keys, { body: 'a day left' }, 3, START + 24 * HOUR);
	const cache = new MemoryCache();
	const { device, server } = clocks();
	server.heard(date(START));
	const first = harness(relay, cache, server);
	await first.connect();
	await first.replay();
	expect(await cache.clockOffset()).toBe(server.offsetMs);
	first.inbox.stop();

	// Offline, the device clock jumps a day and a half ahead: the message looks expired, half a day ago.
	device.now = START + 36 * HOUR;
	const offline = harness(relay, cache, server);
	await offline.connect();
	expect(ids(await offline.inbox.page(EVERYTHING, null))).toEqual([]);
	expect(ids({ messages: await peek(cache).get(['m1']) })).toEqual(['m1']);
	offline.inbox.stop();

	// The clock is put right and a new page load restores the kept offset: the message is back.
	device.now = START + HOUR;
	const fresh = new ServerClock(() => device.now);
	const back = harness(relay, cache, fresh);
	await back.connect();
	expect(ids(await back.inbox.page(EVERYTHING, null))).toEqual(['m1']);
});

test('a new message that expires drops off the unseen badge and one already expired is never told', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	const { device, server } = clocks();
	const { inbox, connect, replay, last, beat } = harness(relay, new MemoryCache(), server);
	const events: InboxEvent[] = [];
	await connect();
	await replay();
	inbox.listen((e) => events.push(e));

	last().event(messageEvent(await relay.publish(keys, { body: 'brief' }, 3, START + HOUR)));
	last().event(messageEvent(await relay.publish(keys, { body: 'stale' }, 3, START - 1)));
	await inbox.settled();
	expect(events.map((e) => (e.type === 'added' ? e.messages.map((m) => m.id).join(' ') : e.type))).toEqual(['m1']);
	expect([...inbox.unseen.keys()]).toEqual(['m1']);

	device.now = START + HOUR;
	beat(HOUR + 1);
	await inbox.settled();
	expect(inbox.unseen.size).toBe(0);
	expect(removals(events).flatMap((r) => r.split(' '))).toContain('m1');
});

test('an expired message leaves the list and its counts', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	await relay.publish(keys, { body: 'brief' }, 3, START + HOUR);
	await relay.publish(keys, { body: 'lasting' }, 3, START + 3 * HOUR);
	const { device, server } = clocks();
	const h = harness(relay, new MemoryCache(), server);
	await h.connect('whsp_tok_x', 'acct-1', [keys.topicId]);
	await h.replay();
	const feed = new Feed(h.inbox, { openMessage: open });
	feed.start([{ topic_id: keys.topicId, private_key: keys.privateKey }]);
	await feed.settled();
	expect(feed.pages.flatMap((p) => p.entries.map((e) => e.id))).toEqual(['m2', 'm1']);

	device.now = START + HOUR;
	h.beat(HOUR + 1);
	await h.inbox.settled();
	await idle();
	expect(feed.pages.flatMap((p) => p.entries.map((e) => e.id))).toEqual(['m2']);
	expect([...feed.opened.keys()]).toEqual(['m2']);
});

test('the clock offset is written again only when it moves by a second or more', async () => {
	const keys = await generateTopicKeyPair();
	const relay = new FakeRelay();
	const cache = new MemoryCache();
	const { device, server } = clocks();
	server.heard(date(START));
	const { inbox, connect, replay, last } = harness(relay, cache, server);
	await connect();
	await replay();
	expect(await cache.clockOffset()).toBe(500);

	// Each answer's offset differs by a few milliseconds: not worth a write.
	device.now = START + 5;
	server.heard(date(START));
	last().event(messageEvent(await relay.publish(keys, { body: 'one' })));
	await inbox.settled();
	expect(await cache.clockOffset()).toBe(500);

	device.now = START - 2_000;
	server.heard(date(START));
	last().event(messageEvent(await relay.publish(keys, { body: 'two' })));
	await inbox.settled();
	expect(await cache.clockOffset()).toBe(2_500);
});
