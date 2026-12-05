import { obj, relayMessage, str, type RelayMessage } from '$lib/api/client';

// The account connection, `WS /v1/account/ws` (docs/PROTOCOL.md §3, Live events): one socket for every topic of the account. The
// client sends `subscribe` with its token and topic ids; the relay replays each topic's stored messages, says `synced`, then sends
// each new message and each removal as it happens. The relay is the only authority on what exists: the app shows what it was sent
// and drops what it is told is gone, and keeps no timers of its own.

export type LiveEvent =
	| { type: 'message'; message: RelayMessage }
	| { type: 'removed'; id: string; topic_id: string }
	| { type: 'synced'; topic_id: string }
	| { type: 'error'; topic_id: string; error: string };

/** The event a text frame carries; null for a frame that isn't JSON, or a `type` this version doesn't know (skipped, not fatal). */
export function parseLiveEvent(text: string): LiveEvent | null {
	try {
		const o = obj(JSON.parse(text));
		switch (o.type) {
			case 'message':
				return { type: 'message', message: relayMessage(o) };
			case 'removed':
				return { type: 'removed', id: str(o, 'id'), topic_id: str(o, 'topic_id') };
			case 'synced':
				return { type: 'synced', topic_id: str(o, 'topic_id') };
			case 'error':
				return { type: 'error', topic_id: str(o, 'topic_id'), error: str(o, 'error') };
			default:
				return null;
		}
	} catch {
		return null;
	}
}

/** The one frame the app sends: follow these topics. Sending a topic again reloads it (its stored messages, then `synced`). */
export function subscribeFrame(token: string, topicIds: readonly string[]): string {
	return JSON.stringify({ type: 'subscribe', token, topic_ids: topicIds });
}

/** The account socket's URL on the origin [page] came from: `wss:` under `https:`. */
export function liveUrl(page: URL): string {
	const url = new URL('/v1/account/ws', page);
	url.protocol = page.protocol === 'https:' ? 'wss:' : 'ws:';
	return url.href;
}

const MAX_BACKOFF_MS = 30_000;

/**
 * How long to wait before reconnect [attempt] (1, 2, …): 1 s, 2 s, 4 s … up to 30 s, spread by ±20% with [random] in [0, 1) so tabs
 * that lost the server together don't all come back at once.
 */
export function backoffMs(attempt: number, random: number): number {
	const base = Math.min(MAX_BACKOFF_MS, 1000 * 2 ** Math.min(Math.max(attempt - 1, 0), 5));
	return Math.round(base * (0.8 + 0.4 * random));
}

/** The socket as the inbox uses it: text in and out, and closing. */
export interface LiveSocket {
	send(text: string): void;
	close(): void;
}

export interface LiveHandlers {
	open(): void;
	message(text: string): void;
	close(code: number, reason: string): void;
}

/** Opens a connection that reports to [handlers]; a test passes a fake. */
export type Connect = (handlers: LiveHandlers) => LiveSocket;

/** The browser's WebSocket to [url]. Once [LiveSocket.close] is called, its handlers hear nothing more. */
export function browserConnect(url: string): Connect {
	return (handlers) => {
		const socket = new WebSocket(url);
		socket.onopen = () => handlers.open();
		socket.onmessage = (event: MessageEvent<unknown>) => {
			if (typeof event.data === 'string') handlers.message(event.data);
		};
		socket.onclose = (event) => handlers.close(event.code, event.reason);
		return {
			send: (text) => socket.send(text),
			close: () => {
				socket.onopen = null;
				socket.onmessage = null;
				socket.onclose = null;
				socket.close(1000);
			}
		};
	};
}
