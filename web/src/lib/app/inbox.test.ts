import { expect, test } from 'vitest';
import type { RelayMessage } from '$lib/api/client';
import { generateTopicKeyPair, seal, type TopicKeyPair } from '$lib/crypto';
import { Inbox } from './inbox.svelte';
import type { LiveHandlers } from './live';

// The inbox against a fake account socket: what the relay would send, frame by frame, with the real crypto opening each message.

/** One connection the inbox opened: what it sent, and a way to play the relay's side. */
class FakeSocket {
	readonly sent: unknown[] = [];
	closed = false;

	constructor(readonly handlers: LiveHandlers) {}

	send(text: string) {
		this.sent.push(JSON.parse(text));
	}

	close() {
		this.closed = true;
	}

	event(event: object) {
		this.handlers.message(JSON.stringify(event));
	}
}

interface Timer {
	ms: number;
	run: () => void;
	cancelled: boolean;
	ran: boolean;
}

/**
 * An inbox whose connections are fake and whose timers run when the test says: [waits] are the waits before reconnecting, which
 * start while it is `reconnecting`, and [beats] the heartbeat's, which start while it is `live`. [clock] is its time.
 */
function harness() {
	const sockets: FakeSocket[] = [];
	const waits: Timer[] = [];
	const beats: Timer[] = [];
	const clock = { now: 0 };
	let ended = 0;
	const inbox: Inbox = new Inbox({
		connect: (handlers) => {
			const socket = new FakeSocket(handlers);
			sockets.push(socket);
			return socket;
		},
		schedule: (run, ms) => {
			const timer: Timer = {
				ms,
				run: () => {
					timer.ran = true;
					run();
				},
				cancelled: false,
				ran: false
			};
			(inbox.status === 'reconnecting' ? waits : beats).push(timer);
			return () => (timer.cancelled = true);
		},
		now: () => clock.now,
		random: () => 0.5,
		onSessionEnded: () => ended++
	});
	return {
		inbox,
		sockets,
		waits,
		beats,
		clock,
		/** The heartbeat timers still to run, by how long each waits. */
		pendingBeats: () => beats.filter((t) => !t.cancelled && !t.ran).map((t) => t.ms),
		/** Runs the heartbeat timer waiting [ms]: the next ping, or the deadline for an answer to the last one. */
		beat: (ms: number) => {
			const timer = beats.find((t) => !t.cancelled && !t.ran && t.ms === ms);
			if (timer === undefined) throw new Error(`no heartbeat timer of ${String(ms)} ms`);
			timer.run();
		},
		ended: () => ended,
		last: () => {
			const socket = sockets.at(-1);
			if (socket === undefined) throw new Error('no socket yet');
			return socket;
		}
	};
}

let time = 1_800_000_000_000;

async function message(keys: TopicKeyPair, body: string, id = `m${time}`): Promise<RelayMessage & { type: 'message' }> {
	return {
		type: 'message',
		id,
		topic_id: keys.topicId,
		version: 1,
		ciphertext: await seal(keys.publicKey, { body, title: null }),
		created_at_ms: time++,
		priority: 3
	};
}

const topic = (keys: TopicKeyPair) => ({ topic_id: keys.topicId, private_key: keys.privateKey });

function bodies(inbox: Inbox): string[] {
	return inbox.messages.map((m) => m.payload.body);
}

test('the inbox subscribes every topic and shows what each replays newest first once synced', async () => {
	const { inbox, last } = harness();
	const a = await generateTopicKeyPair();
	const b = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a), topic(b)]);
	expect(inbox.status).toBe('connecting');
	last().handlers.open();
	expect(inbox.status).toBe('live');
	expect(last().sent).toEqual([{ type: 'subscribe', token: 'whsp_tok_x', topic_ids: [a.topicId, b.topicId] }]);

	last().event(await message(a, 'first'));
	last().event(await message(b, 'second'));
	last().event({ type: 'synced', topic_id: a.topicId });
	await inbox.settled();
	expect(bodies(inbox)).toEqual(['first']);
	expect(inbox.loaded).toBe(false);

	last().event({ type: 'synced', topic_id: b.topicId });
	await inbox.settled();
	expect(bodies(inbox)).toEqual(['second', 'first']);
	expect(inbox.loaded).toBe(true);
});

test('live messages arrive and a removal takes exactly that message away', async () => {
	const { inbox, last } = harness();
	const a = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a)]);
	last().handlers.open();
	const kept = await message(a, 'kept');
	last().event(kept);
	last().event({ type: 'synced', topic_id: a.topicId });
	const gone = await message(a, 'gone');
	last().event(gone);
	await inbox.settled();
	expect(bodies(inbox)).toEqual(['gone', 'kept']);

	last().event({ type: 'removed', id: gone.id, topic_id: a.topicId });
	last().event({ type: 'removed', id: 'never-seen', topic_id: a.topicId });
	await inbox.settled();
	expect(bodies(inbox)).toEqual(['kept']);
});

test('a removal right behind its message is not overtaken while the message opens', async () => {
	const { inbox, last } = harness();
	const a = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a)]);
	last().handlers.open();
	last().event({ type: 'synced', topic_id: a.topicId });
	const brief = await message(a, 'brief');
	last().event(brief);
	last().event({ type: 'removed', id: brief.id, topic_id: a.topicId });
	await inbox.settled();
	expect(bodies(inbox)).toEqual([]);
});

test('a dropped connection reconnects after a wait and reloads so what went meanwhile disappears', async () => {
	const { inbox, sockets, waits, last } = harness();
	const a = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a)]);
	last().handlers.open();
	const stays = await message(a, 'stays');
	const deletedOffline = await message(a, 'deleted while offline');
	last().event(stays);
	last().event(deletedOffline);
	last().event({ type: 'synced', topic_id: a.topicId });
	await inbox.settled();

	last().handlers.close(1006, '');
	expect(inbox.status).toBe('reconnecting');
	expect(waits.map((w) => w.ms)).toEqual([1000]);
	// Until the reload, the list stays as it was: nothing flickers.
	expect(bodies(inbox)).toEqual(['deleted while offline', 'stays']);

	waits[0]?.run();
	expect(sockets).toHaveLength(2);
	last().handlers.open();
	expect(last().sent).toEqual([{ type: 'subscribe', token: 'whsp_tok_x', topic_ids: [a.topicId] }]);
	const arrivedOffline = await message(a, 'sent while offline');
	last().event(stays);
	last().event(arrivedOffline);
	await inbox.settled();
	expect(bodies(inbox)).toEqual(['deleted while offline', 'stays']);
	last().event({ type: 'synced', topic_id: a.topicId });
	await inbox.settled();
	expect(bodies(inbox)).toEqual(['sent while offline', 'stays']);
	expect(inbox.status).toBe('live');
});

test('each failed reconnect waits longer up to thirty seconds and a sync starts over', async () => {
	const { inbox, waits, last } = harness();
	const a = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a)]);
	for (let i = 0; i < 7; i++) {
		last().handlers.close(1006, '');
		waits.at(-1)?.run();
	}
	expect(waits.map((w) => w.ms)).toEqual([1000, 2000, 4000, 8000, 16000, 30000, 30000]);

	last().handlers.open();
	last().event({ type: 'synced', topic_id: a.topicId });
	await inbox.settled();
	last().handlers.close(1006, '');
	expect(waits.at(-1)?.ms).toBe(1000);
});

test('retry now skips the wait', async () => {
	const { inbox, sockets, waits, last } = harness();
	inbox.start('whsp_tok_x', [topic(await generateTopicKeyPair())]);
	last().handlers.close(1006, '');
	inbox.retryNow();
	expect(waits[0]?.cancelled).toBe(true);
	expect(sockets).toHaveLength(2);
	expect(inbox.status).toBe('reconnecting');
	last().handlers.open();
	expect(inbox.status).toBe('live');
});

test('a connection that stops answering the heartbeat is dropped and reconnected', async () => {
	const keys = await generateTopicKeyPair();
	const { inbox, sockets, waits, pendingBeats, beat, last } = harness();
	inbox.start('whsp_tok_x', [topic(keys)]);
	last().handlers.open();
	last().event(await message(keys, 'shown'));
	last().event({ type: 'synced', topic_id: keys.topicId });
	await inbox.settled();
	expect(pendingBeats()).toEqual([30_000]);

	// Answered: a pong (or any frame) clears the wait for one.
	beat(30_000);
	expect(last().sent.at(-1)).toEqual({ type: 'ping' });
	expect(pendingBeats()).toEqual([30_000, 10_000]);
	last().event({ type: 'pong' });
	expect(pendingBeats()).toEqual([30_000]);

	// Unanswered: the connection is dead though it never closed, and goes the way of any drop, the list kept until the reload.
	const quiet = last();
	beat(30_000);
	beat(10_000);
	expect(quiet.closed).toBe(true);
	expect(inbox.status).toBe('reconnecting');
	expect(waits.map((w) => w.ms)).toEqual([1000]);
	expect(pendingBeats()).toEqual([]);
	expect(bodies(inbox)).toEqual(['shown']);
	quiet.event(await message(keys, 'from the dead connection'));
	await inbox.settled();
	expect(bodies(inbox)).toEqual(['shown']);

	waits[0]?.run();
	expect(sockets).toHaveLength(2);
	last().handlers.open();
	expect(inbox.status).toBe('live');
	expect(last().sent).toEqual([{ type: 'subscribe', token: 'whsp_tok_x', topic_ids: [keys.topicId] }]);
	expect(pendingBeats()).toEqual([30_000]);
});

test('waking checks a live connection that has been quiet and retries a dropped one now', async () => {
	const { inbox, sockets, waits, pendingBeats, clock, last } = harness();
	inbox.start('whsp_tok_x', [topic(await generateTopicKeyPair())]);
	last().handlers.open();
	clock.now = 9_999;
	inbox.wake();
	expect(last().sent.map((f) => (f as { type: string }).type)).toEqual(['subscribe']);
	clock.now = 10_000;
	inbox.wake();
	expect(last().sent.at(-1)).toEqual({ type: 'ping' });
	expect(pendingBeats()).toEqual([30_000, 10_000]);

	last().handlers.close(1006, '');
	inbox.wake();
	expect(waits[0]?.cancelled).toBe(true);
	expect(sockets).toHaveLength(2);
});

test('a refused token ends the session and a refused frame stops retrying', async () => {
	const ended = harness();
	ended.inbox.start('whsp_tok_revoked', [topic(await generateTopicKeyPair())]);
	ended.last().handlers.open();
	ended.last().handlers.close(1008, 'invalid_token');
	expect(ended.ended()).toBe(1);
	expect(ended.inbox.status).toBe('idle');
	expect(ended.waits).toEqual([]);

	const refused = harness();
	refused.inbox.start('whsp_tok_x', [topic(await generateTopicKeyPair())]);
	refused.last().handlers.close(1008, 'bad_request');
	expect(refused.inbox.status).toBe('failed');
	expect(refused.inbox.failure).toBe('bad_request');
	expect(refused.waits).toEqual([]);
});

test('a topic added later is subscribed on its own and one removed leaves the list', async () => {
	const { inbox, last } = harness();
	const a = await generateTopicKeyPair();
	const b = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a)]);
	last().handlers.open();
	last().event(await message(a, 'from a'));
	last().event({ type: 'synced', topic_id: a.topicId });

	inbox.start('whsp_tok_x', [topic(a), topic(b)]);
	expect(last().sent.at(-1)).toEqual({ type: 'subscribe', token: 'whsp_tok_x', topic_ids: [b.topicId] });
	last().event(await message(b, 'from b'));
	last().event({ type: 'synced', topic_id: b.topicId });
	await inbox.settled();
	expect(bodies(inbox)).toEqual(['from b', 'from a']);

	inbox.setTopics([topic(b)]);
	expect(bodies(inbox)).toEqual(['from b']);
});

test('a topic the relay refuses is dropped and named', async () => {
	const { inbox, last } = harness();
	const a = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a)]);
	last().handlers.open();
	last().event(await message(a, 'old'));
	last().event({ type: 'synced', topic_id: a.topicId });
	last().event({ type: 'error', topic_id: a.topicId, error: 'unknown_topic', message: 'gone' });
	await inbox.settled();
	expect(bodies(inbox)).toEqual([]);
	expect([...inbox.refusedTopics]).toEqual([[a.topicId, 'unknown_topic']]);
});

test('a message its key cannot open and a frame of an unknown type are skipped', async () => {
	const { inbox, last } = harness();
	const a = await generateTopicKeyPair();
	const other = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a)]);
	last().handlers.open();
	last().event({ ...(await message(other, 'sealed to another key')), topic_id: a.topicId });
	last().event({ type: 'something_newer', topic_id: a.topicId });
	last().handlers.message('not json');
	last().event(await message(a, 'readable'));
	last().event({ type: 'synced', topic_id: a.topicId });
	await inbox.settled();
	expect(bodies(inbox)).toEqual(['readable']);
});

test('stopping closes the connection and forgets every message', async () => {
	const { inbox, last } = harness();
	const a = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a)]);
	last().handlers.open();
	last().event(await message(a, 'secret'));
	last().event({ type: 'synced', topic_id: a.topicId });
	await inbox.settled();
	const socket = last();
	inbox.stop();
	expect(socket.closed).toBe(true);
	expect(inbox.messages).toEqual([]);
	// A late frame from the closed connection changes nothing.
	socket.event(await message(a, 'late'));
	await inbox.settled();
	expect(inbox.messages).toEqual([]);
});

test('a message gone from the relay outside the connection leaves the list', async () => {
	const { inbox, last } = harness();
	const a = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a)]);
	last().handlers.open();
	const sent = await message(a, 'already deleted');
	last().event(sent);
	last().event({ type: 'synced', topic_id: a.topicId });
	await inbox.settled();
	inbox.gone(a.topicId, sent.id);
	expect(inbox.messages).toEqual([]);
});

test('only what arrives after the first load is new and looking at the inbox clears it', async () => {
	const { inbox, last } = harness();
	const a = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a)]);
	last().handlers.open();
	last().event(await message(a, 'stored before'));
	last().event({ type: 'synced', topic_id: a.topicId });
	await inbox.settled();
	expect(inbox.unseen.size).toBe(0);

	const first = await message(a, 'first new');
	const second = await message(a, 'second new');
	last().event(first);
	last().event(second);
	await inbox.settled();
	expect([...inbox.unseen].sort()).toEqual([first.id, second.id].sort());

	last().event({ type: 'removed', id: first.id, topic_id: a.topicId });
	await inbox.settled();
	expect([...inbox.unseen]).toEqual([second.id]);

	inbox.markSeen();
	expect(inbox.unseen.size).toBe(0);
	last().event(await message(a, 'after looking'));
	await inbox.settled();
	expect(inbox.unseen.size).toBe(1);
});

test('what a reconnect finds is new but what was already shown is not', async () => {
	const { inbox, waits, last } = harness();
	const a = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a)]);
	last().handlers.open();
	const old = await message(a, 'old');
	last().event(old);
	last().event({ type: 'synced', topic_id: a.topicId });
	await inbox.settled();

	last().handlers.close(1006, '');
	waits.at(-1)?.run();
	last().handlers.open();
	const missed = await message(a, 'sent while away');
	last().event(old);
	last().event(missed);
	last().event({ type: 'synced', topic_id: a.topicId });
	await inbox.settled();
	expect([...inbox.unseen]).toEqual([missed.id]);
});

test('a topic added later counts as new only what arrives after it loads', async () => {
	const { inbox, last } = harness();
	const a = await generateTopicKeyPair();
	const b = await generateTopicKeyPair();
	inbox.start('whsp_tok_x', [topic(a)]);
	last().handlers.open();
	last().event({ type: 'synced', topic_id: a.topicId });
	inbox.setTopics([topic(a), topic(b)]);
	last().event(await message(b, 'stored on b'));
	last().event({ type: 'synced', topic_id: b.topicId });
	await inbox.settled();
	expect(inbox.unseen.size).toBe(0);
	last().event(await message(b, 'new on b'));
	await inbox.settled();
	expect(inbox.unseen.size).toBe(1);

	inbox.stop();
	expect(inbox.unseen.size).toBe(0);
});
