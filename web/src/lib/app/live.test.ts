import { expect, test } from 'vitest';
import { backoffMs, liveUrl, parseLiveEvent, subscribeFrame } from './live';

test('each event type the relay sends is read and an unknown one is skipped', () => {
	const message = { id: 'm1', topic_id: 't1', version: 1, ciphertext: 'c', created_at_ms: 5, priority: 4 };
	expect(parseLiveEvent(JSON.stringify({ type: 'message', ...message }))).toEqual({ type: 'message', message });
	expect(parseLiveEvent('{"type":"removed","id":"m1","topic_id":"t1"}')).toEqual({
		type: 'removed',
		id: 'm1',
		topic_id: 't1'
	});
	expect(parseLiveEvent('{"type":"synced","topic_id":"t1"}')).toEqual({ type: 'synced', topic_id: 't1' });
	expect(parseLiveEvent('{"type":"error","topic_id":"t1","error":"unknown_topic","message":"x"}')).toEqual({
		type: 'error',
		topic_id: 't1',
		error: 'unknown_topic'
	});
	expect(parseLiveEvent('{"type":"later","topic_id":"t1"}')).toBeNull();
	expect(parseLiveEvent('{"type":"removed","id":1}')).toBeNull();
	expect(parseLiveEvent('[]')).toBeNull();
	expect(parseLiveEvent('nope')).toBeNull();
});

test('the subscribe frame carries the token and the topic ids', () => {
	expect(JSON.parse(subscribeFrame('whsp_tok_x', ['a', 'b']))).toEqual({
		type: 'subscribe',
		token: 'whsp_tok_x',
		topic_ids: ['a', 'b']
	});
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
