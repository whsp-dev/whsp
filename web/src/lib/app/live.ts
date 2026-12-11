import { WHSP_CLIENT } from '$lib/api/client';
import { numberedMessage, obj, seq, str, type NumberedMessage } from '$lib/api/client';

// The account connection, `WS /v1/account/ws` (docs/PROTOCOL.md §3, Live events and Sync), following the whole account from a
// cursor: the client sends `subscribe` with its token and `since`; the relay replays every change after it, says `synced`, then
// sends each change as it happens, each numbered with its `seq`. The relay is the only authority on what exists: the app shows what
// it was sent and drops what it is told is gone, and keeps no timers of its own beyond the heartbeat that tells a live connection
// from a dead one.

export type LiveEvent =
	| { type: 'message'; message: NumberedMessage }
	| { type: 'removed'; id: string; topic_id: string; seq: number }
	| { type: 'topic_removed'; topic_id: string; seq: number }
	| { type: 'synced'; seq: number }
	| { type: 'pong' };

/** The event a text frame carries; null for a frame that isn't JSON, or a `type` this version doesn't know (skipped, not fatal). */
export function parseLiveEvent(text: string): LiveEvent | null {
	try {
		const o = obj(JSON.parse(text));
		switch (o.type) {
			case 'message':
				return { type: 'message', message: numberedMessage(o) };
			case 'removed':
				return { type: 'removed', id: str(o, 'id'), topic_id: str(o, 'topic_id'), seq: seq(o, 'seq') };
			case 'topic_removed':
				return { type: 'topic_removed', topic_id: str(o, 'topic_id'), seq: seq(o, 'seq') };
			case 'synced':
				return { type: 'synced', seq: seq(o, 'seq') };
			case 'pong':
				return { type: 'pong' };
			default:
				return null;
		}
	} catch {
		return null;
	}
}

/**
 * Follow the whole account from [since], the cursor of the last change applied (`0` for an account with none). It names this web
 * as `client`, what every request's `Whsp-Client` says: a browser can't set a header on a WebSocket.
 */
export function followFrame(token: string, since: number): string {
	return JSON.stringify({ type: 'subscribe', token, since, client: WHSP_CLIENT });
}

/** The heartbeat: the relay answers it with `pong`, after whatever it already had waiting for this connection. */
export function pingFrame(): string {
	return JSON.stringify({ type: 'ping' });
}

/** The account socket's URL on the origin [page] came from: `wss:` under `https:`. */
export function liveUrl(page: URL): string {
	const url = new URL('/v1/account/ws', page);
	url.protocol = page.protocol === 'https:' ? 'wss:' : 'ws:';
	return url.href;
}

/**
 * How long the connection may be down before the inbox says so. Opening it usually takes less, so until then the live dot holds
 * still and says nothing, and a quick (re)connect never flashes a warning.
 */
export const LIVE_GRACE_MS = 1000;

const MAX_BACKOFF_MS = 30_000;

/**
 * How long to wait before reconnect [attempt] (1, 2, …): 1 s, 2 s, 4 s … up to 30 s, spread by ±20% with [random] in [0, 1) so tabs
 * that lost the server together don't all come back at once.
 */
export function backoffMs(attempt: number, random: number): number {
	const base = Math.min(MAX_BACKOFF_MS, 1000 * 2 ** Math.min(Math.max(attempt - 1, 0), 5));
	return Math.round(base * (0.8 + 0.4 * random));
}

/** How often the app pings the relay on the account socket, and how long it waits for any frame back (docs/PROTOCOL.md §3). */
export const HEARTBEAT_INTERVAL_MS = 30_000;
export const HEARTBEAT_TIMEOUT_MS = 10_000;

export interface HeartbeatOptions {
	/** Sends a ping. */
	ping: () => void;
	/** Nothing came back in time: the connection is dead, however open the browser thinks it is. */
	dead: () => void;
	/** Runs [run] after [ms]; gives a function that cancels it. */
	schedule: (run: () => void, ms: number) => () => void;
	now: () => number;
}

/**
 * Tells a live connection from a dead one the browser still calls open (a laptop waking, a proxy that dropped it quietly): a browser
 * never sees WebSocket pings, so the app pings the relay itself. Every [HEARTBEAT_INTERVAL_MS] it sends one; when no frame at all
 * arrives within [HEARTBEAT_TIMEOUT_MS] of it, the connection is [HeartbeatOptions.dead]. Any frame counts, since a pong waits behind
 * whatever the relay was already sending.
 */
export class Heartbeat {
	readonly #options: HeartbeatOptions;
	#lastHeardMs = 0;
	#cancelNext: (() => void) | null = null;
	#cancelDeadline: (() => void) | null = null;

	constructor(options: HeartbeatOptions) {
		this.#options = options;
	}

	/** The connection opened. */
	start(): void {
		this.#lastHeardMs = this.#options.now();
		this.#next();
	}

	/** A frame arrived. */
	heard(): void {
		this.#lastHeardMs = this.#options.now();
		this.#cancelDeadline?.();
		this.#cancelDeadline = null;
	}

	/**
	 * The tab is visible again: a connection heard from in the last [HEARTBEAT_TIMEOUT_MS] is trusted, any other is pinged now rather
	 * than at the next beat, which timers in a hidden tab may have pushed far off.
	 */
	wake(): void {
		if (this.#options.now() - this.#lastHeardMs >= HEARTBEAT_TIMEOUT_MS) this.#beat();
	}

	/** The connection is gone: no more pings. */
	stop(): void {
		this.#cancelNext?.();
		this.#cancelNext = null;
		this.#cancelDeadline?.();
		this.#cancelDeadline = null;
	}

	#next(): void {
		this.#cancelNext?.();
		this.#cancelNext = this.#options.schedule(() => this.#beat(), HEARTBEAT_INTERVAL_MS);
	}

	#beat(): void {
		this.#next();
		if (this.#cancelDeadline !== null) return;
		this.#options.ping();
		this.#cancelDeadline = this.#options.schedule(() => {
			this.#cancelDeadline = null;
			this.stop();
			this.#options.dead();
		}, HEARTBEAT_TIMEOUT_MS);
	}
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
