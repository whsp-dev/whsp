import { WHSP_CLIENT } from '$lib/api/client';
import { expect, test } from 'vitest';
import {
	backoffMs,
	followFrame,
	Heartbeat,
	HEARTBEAT_INTERVAL_MS,
	HEARTBEAT_TIMEOUT_MS,
	liveUrl,
	parseLiveEvent,
	pingFrame
} from './live';

test('each event type the relay sends is read and an unknown one is skipped', () => {
	const message = { id: 'm1', topic_id: 't1', version: 1, ciphertext: 'c', created_at_ms: 5, priority: 4, seq: 9 };
	expect(parseLiveEvent(JSON.stringify({ type: 'message', ...message }))).toEqual({ type: 'message', message });
	expect(parseLiveEvent('{"type":"removed","id":"m1","topic_id":"t1","seq":10}')).toEqual({
		type: 'removed',
		id: 'm1',
		topic_id: 't1',
		seq: 10
	});
	expect(parseLiveEvent('{"type":"topic_removed","topic_id":"t1","seq":11}')).toEqual({
		type: 'topic_removed',
		topic_id: 't1',
		seq: 11
	});
	expect(parseLiveEvent('{"type":"synced","seq":11}')).toEqual({ type: 'synced', seq: 11 });
	expect(parseLiveEvent('{"type":"pong"}')).toEqual({ type: 'pong' });
	expect(parseLiveEvent('{"type":"later","topic_id":"t1"}')).toBeNull();
	expect(parseLiveEvent('{"type":"removed","id":1}')).toBeNull();
	// Following the account, every change is numbered: one without its seq isn't one this connection sends.
	expect(parseLiveEvent(JSON.stringify({ type: 'message', ...message, seq: undefined }))).toBeNull();
	expect(parseLiveEvent('{"type":"synced","seq":-1}')).toBeNull();
	expect(parseLiveEvent('[]')).toBeNull();
	expect(parseLiveEvent('nope')).toBeNull();
});

test('the subscribe frame carries the token and the cursor', () => {
	expect(JSON.parse(followFrame('whsp_tok_x', 42))).toEqual({
		type: 'subscribe',
		token: 'whsp_tok_x',
		since: 42,
		client: WHSP_CLIENT
	});
});

test('the ping frame is only its type', () => {
	expect(pingFrame()).toBe('{"type":"ping"}');
});

test('the live url is the account socket on the page origin', () => {
	expect(liveUrl(new URL('https://whsp.dev/app?x=1'))).toBe('wss://whsp.dev/v1/account/ws');
	expect(liveUrl(new URL('http://127.0.0.1:8080/app/topics'))).toBe('ws://127.0.0.1:8080/v1/account/ws');
});

test('reconnects wait twice as long each time up to thirty seconds spread a little', () => {
	expect([1, 2, 3, 4, 5, 6, 7, 20].map((n) => backoffMs(n, 0.5))).toEqual([
		1000, 2000, 4000, 8000, 16000, 30000, 30000, 30000
	]);
	expect(backoffMs(1, 0)).toBe(800);
	expect(backoffMs(1, 0.999)).toBe(1200);
});

/**
 * A heartbeat on a fake clock: [advance] moves time on, running each timer when it comes due. With [answering] on, the relay answers
 * each ping a tenth of a second later.
 */
function beating() {
	let now = 0;
	const timers: { at: number; run: () => void; cancelled: boolean }[] = [];
	const counts = { pings: 0, dead: 0 };
	const relay = { answering: true };
	const schedule = (run: () => void, ms: number) => {
		const timer = { at: now + ms, run, cancelled: false };
		timers.push(timer);
		return () => (timer.cancelled = true);
	};
	const heartbeat: Heartbeat = new Heartbeat({
		ping: () => {
			counts.pings++;
			if (relay.answering) schedule(() => heartbeat.heard(), 100);
		},
		dead: () => counts.dead++,
		schedule,
		now: () => now
	});
	function advance(ms: number) {
		const end = now + ms;
		for (;;) {
			const due = timers.filter((t) => !t.cancelled && t.at <= end).sort((a, b) => a.at - b.at)[0];
			if (due === undefined) break;
			now = due.at;
			due.cancelled = true;
			due.run();
		}
		now = end;
	}
	return { heartbeat, advance, counts, relay };
}

test('the heartbeat pings every thirty seconds and an answered ping keeps the connection', () => {
	const { heartbeat, advance, counts } = beating();
	heartbeat.start();
	advance(HEARTBEAT_INTERVAL_MS - 1);
	expect(counts.pings).toBe(0);
	advance(1);
	expect(counts.pings).toBe(1);
	advance(10 * HEARTBEAT_INTERVAL_MS);
	expect(counts).toEqual({ pings: 11, dead: 0 });
});

test('no frame within ten seconds of a ping is a dead connection and the pings stop', () => {
	const { heartbeat, advance, counts, relay } = beating();
	relay.answering = false;
	heartbeat.start();
	advance(HEARTBEAT_INTERVAL_MS + HEARTBEAT_TIMEOUT_MS - 1);
	expect(counts).toEqual({ pings: 1, dead: 0 });
	advance(1);
	expect(counts).toEqual({ pings: 1, dead: 1 });
	advance(10 * HEARTBEAT_INTERVAL_MS);
	expect(counts).toEqual({ pings: 1, dead: 1 });
});

test('any frame answers a ping since a pong waits behind what the relay was sending', () => {
	const { heartbeat, advance, counts, relay } = beating();
	relay.answering = false;
	heartbeat.start();
	advance(HEARTBEAT_INTERVAL_MS + HEARTBEAT_TIMEOUT_MS - 1);
	heartbeat.heard();
	advance(HEARTBEAT_TIMEOUT_MS);
	expect(counts.dead).toBe(0);
});

test('waking pings at once only when nothing was heard for ten seconds and never twice at a time', () => {
	const { heartbeat, advance, counts, relay } = beating();
	heartbeat.start();
	advance(HEARTBEAT_TIMEOUT_MS - 1);
	heartbeat.wake();
	expect(counts.pings).toBe(0);
	advance(1);
	relay.answering = false;
	heartbeat.wake();
	heartbeat.wake();
	expect(counts.pings).toBe(1);
	advance(HEARTBEAT_TIMEOUT_MS);
	expect(counts).toEqual({ pings: 1, dead: 1 });
});

test('waking starts the beat over so the next ping is thirty seconds later', () => {
	const { heartbeat, advance, counts } = beating();
	heartbeat.start();
	advance(20_000);
	heartbeat.wake();
	expect(counts.pings).toBe(1);
	advance(HEARTBEAT_INTERVAL_MS - 1);
	expect(counts.pings).toBe(1);
	advance(1);
	expect(counts).toEqual({ pings: 2, dead: 0 });
});

test('a stopped heartbeat sends nothing and never calls a connection dead', () => {
	const { heartbeat, advance, counts, relay } = beating();
	relay.answering = false;
	heartbeat.start();
	advance(HEARTBEAT_INTERVAL_MS);
	heartbeat.stop();
	advance(10 * HEARTBEAT_INTERVAL_MS);
	expect(counts).toEqual({ pings: 1, dead: 0 });
});
