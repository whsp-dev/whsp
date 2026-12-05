/* eslint-disable svelte/prefer-svelte-reactivity -- The inbox works on plain maps and sets of its own and hands the page fresh
   immutable copies through $state.raw, once per change: reactive collections would track every one of thousands of entries. */
import type { RelayMessage } from '$lib/api/client';
import { open, type NotificationPayload } from '$lib/crypto';
import {
	backoffMs,
	Heartbeat,
	parseLiveEvent,
	pingFrame,
	subscribeFrame,
	type Connect,
	type LiveEvent,
	type LiveSocket
} from './live';

// The live inbox: every message the relay holds for the account's topics, opened in the browser, kept current over one account
// connection (docs/PROTOCOL.md §3, Live events). The relay is the authority on what exists: a message appears when the relay sends
// it and goes when the relay says it was removed (expired, deleted, pushed out by the topic's cap). The inbox keeps no timers of its
// own beyond the wait before reconnecting and the heartbeat.
//
// A dropped connection loses nothing: the inbox reconnects (waiting longer after each failure) and subscribes again, which has the
// relay replay each topic's stored messages; when a topic says `synced`, what it replayed replaces what was shown, so a message
// deleted or expired while the connection was down disappears. Until then the old list stays on screen, so nothing flickers. A
// connection that went quiet without closing (a laptop waking, a proxy dropping it) is found by the heartbeat and treated the same.

/**
 * `idle` before [Inbox.start]; `connecting` on the way to the first connection; `live` while connected; `reconnecting` while waiting
 * to connect again; `failed` when the relay refused the connection in a way retrying won't fix.
 */
export type InboxStatus = 'idle' | 'connecting' | 'live' | 'reconnecting' | 'failed';

/** A message opened here: what the relay knows of it ([id], [topicId], [createdAtMs], [priority]) and what only the topic's key opens. */
export interface InboxMessage {
	readonly id: string;
	readonly topicId: string;
	readonly createdAtMs: number;
	readonly priority: number;
	readonly payload: NotificationPayload;
}

/** What the inbox needs of a vault topic: its id and the key that opens its messages. */
export interface InboxTopic {
	readonly topic_id: string;
	readonly private_key: string;
}

export interface InboxOptions {
	connect: Connect;
	/** Opens a message; the real crypto unless a test says otherwise. */
	openMessage?: (privateKey: string, topicId: string, ciphertext: string) => Promise<NotificationPayload>;
	/** Runs [run] after [ms]; gives a function that cancels it. */
	schedule?: (run: () => void, ms: number) => () => void;
	/** The time in milliseconds, for the heartbeat. */
	now?: () => number;
	random?: () => number;
	/** The relay refused the token: the session has ended (revoked, or the account recovered elsewhere). */
	onSessionEnded?: () => void;
}

const defaultSchedule = (run: () => void, ms: number) => {
	const timer = setTimeout(run, ms);
	return () => clearTimeout(timer);
};

/** The close code and reason a refused connection gets (docs/PROTOCOL.md §3). */
const POLICY = 1008;
/** What the browser reports for a connection that ended without a close frame. */
const ABNORMAL = 1006;

export class Inbox {
	status = $state<InboxStatus>('idle');
	/** Every message held for the account's topics, newest first; muted topics included (the page leaves them out). */
	messages = $state.raw<readonly InboxMessage[]>([]);
	/** Topics whose stored messages are still on their way, on the first connection or after a reconnect. */
	loadingTopics = $state.raw<ReadonlySet<string>>(new Set());
	/** Topics the relay refused (by topic id, the error code): one unregistered on another device, say. */
	refusedTopics = $state.raw<ReadonlyMap<string, string>>(new Map());
	/** Why the connection [failed], as the relay's close reason. */
	failure = $state<string | null>(null);
	/** Whether every topic has been loaded at least once since [start]. */
	loaded = $state(false);
	/**
	 * Messages that arrived since the inbox was last looked at ([markSeen]): new ones on the live connection, and ones a reconnect
	 * found. What was already stored when [start] connected isn't new; nothing about what was read is kept anywhere.
	 */
	unseen = $state.raw<ReadonlySet<string>>(new Set());

	readonly #connect: Connect;
	readonly #open: (privateKey: string, topicId: string, ciphertext: string) => Promise<NotificationPayload>;
	readonly #schedule: (run: () => void, ms: number) => () => void;
	readonly #now: () => number;
	readonly #random: () => number;
	readonly #onSessionEnded: () => void;

	#token: string | null = null;
	#topics = new Map<string, InboxTopic>();
	/** What is shown, by topic then id. */
	#shown = new Map<string, Map<string, InboxMessage>>();
	/** A topic being (re)loaded: what it has replayed so far, which replaces [#shown]'s copy at `synced`. */
	#incoming = new Map<string, Map<string, InboxMessage>>();
	/** The ids on the list as of the last rebuild: one not among them is arriving now. */
	#known = new Set<string>();
	/** Topics loaded at least once since [start]: their arrivals from then on are new, not what was stored before. */
	#primed = new Set<string>();
	#socket: LiveSocket | null = null;
	#heartbeat: Heartbeat | null = null;
	/** Which connection is current: events from an older one are dropped. */
	#generation = 0;
	#attempt = 0;
	#cancelRetry: (() => void) | null = null;
	/** Events are handled one at a time, in order: opening a message is asynchronous, and a removal must not overtake it. */
	#queue: Promise<void> = Promise.resolve();

	constructor(options: InboxOptions) {
		this.#connect = options.connect;
		this.#open = options.openMessage ?? open;
		this.#schedule = options.schedule ?? defaultSchedule;
		this.#now = options.now ?? Date.now;
		this.#random = options.random ?? Math.random;
		this.#onSessionEnded = options.onSessionEnded ?? (() => undefined);
	}

	/** Connects with [token] and follows [topics]. With the token it already has, only the topics change. */
	start(token: string, topics: readonly InboxTopic[]): void {
		if (token === this.#token) {
			this.setTopics(topics);
			return;
		}
		this.stop();
		this.#token = token;
		this.#topics = new Map(topics.map((t) => [t.topic_id, t]));
		this.status = 'connecting';
		this.#dial();
	}

	/** Follows [topics] from now on: a new one is loaded, one no longer there is dropped from the list. */
	setTopics(topics: readonly InboxTopic[]): void {
		if (this.#token === null) return;
		const next = new Map(topics.map((t) => [t.topic_id, t]));
		const added = [...next.keys()].filter((id) => !this.#topics.has(id));
		const dropped = [...this.#topics.keys()].filter((id) => !next.has(id));
		this.#topics = next;
		for (const id of dropped) this.#forget(id);
		if (added.length > 0 && this.status === 'live') this.#subscribe(added);
		if (dropped.length > 0) this.#publish();
	}

	/** Disconnects and forgets every message: signing out or locking. */
	stop(): void {
		this.#generation++;
		this.#cancelRetry?.();
		this.#cancelRetry = null;
		this.#heartbeat?.stop();
		this.#heartbeat = null;
		this.#socket?.close();
		this.#socket = null;
		this.#token = null;
		this.#topics = new Map();
		this.#shown = new Map();
		this.#incoming = new Map();
		this.#attempt = 0;
		this.#queue = Promise.resolve();
		this.status = 'idle';
		this.messages = [];
		this.loadingTopics = new Set();
		this.refusedTopics = new Map();
		this.failure = null;
		this.loaded = false;
		this.unseen = new Set();
		this.#known = new Set();
		this.#primed = new Set();
	}

	/** While waiting to reconnect, tries now (the browser says it's back online, say). */
	retryNow(): void {
		if (this.status !== 'reconnecting') return;
		this.#cancelRetry?.();
		this.#cancelRetry = null;
		this.#dial();
	}

	/**
	 * The tab is visible again, perhaps after a long while hidden (or asleep): a connection that looks live is checked at once, and
	 * one waiting to reconnect tries now.
	 */
	wake(): void {
		if (this.status === 'live') this.#heartbeat?.wake();
		else this.retryNow();
	}

	/**
	 * The relay said, outside the connection, that it doesn't hold this message (a delete answered `404 not_found`): drop it, as a
	 * `removed` event would.
	 */
	gone(topicId: string, id: string): void {
		this.#remove(topicId, id);
	}

	/** The inbox is being looked at: nothing on it is new any more. */
	markSeen(): void {
		if (this.unseen.size > 0) this.unseen = new Set();
	}

	/** Resolves once every event received so far has been handled; for tests. */
	settled(): Promise<void> {
		return this.#queue;
	}

	#dial(): void {
		const generation = ++this.#generation;
		const current = () => generation === this.#generation;
		this.#socket = this.#connect({
			open: () => {
				if (!current()) return;
				this.status = 'live';
				this.#subscribe([...this.#topics.keys()]);
				this.#heartbeat = new Heartbeat({
					ping: () => this.#socket?.send(pingFrame()),
					dead: () => {
						if (current()) this.#dead();
					},
					schedule: this.#schedule,
					now: this.#now
				});
				this.#heartbeat.start();
			},
			message: (text) => {
				if (!current()) return;
				this.#heartbeat?.heard();
				const event = parseLiveEvent(text);
				if (event === null) return;
				this.#queue = this.#queue.then(() => (current() ? this.#handle(event, current) : undefined));
			},
			close: (code, reason) => {
				if (current()) this.#closed(code, reason);
			}
		});
	}

	#subscribe(topicIds: string[]): void {
		if (topicIds.length === 0 || this.#token === null || this.#socket === null) return;
		for (const id of topicIds) this.#incoming.set(id, new Map());
		this.loadingTopics = new Set([...this.loadingTopics, ...topicIds]);
		this.#socket.send(subscribeFrame(this.#token, topicIds));
	}

	/** The heartbeat went unanswered: the connection is dead though never closed. Drop it and reconnect as after any drop. */
	#dead(): void {
		this.#generation++;
		this.#socket?.close();
		this.#closed(ABNORMAL, '');
	}

	#closed(code: number, reason: string): void {
		this.#heartbeat?.stop();
		this.#heartbeat = null;
		this.#socket = null;
		this.#incoming = new Map();
		if (code === POLICY && reason === 'invalid_token') {
			this.stop();
			this.#onSessionEnded();
			return;
		}
		if (code === POLICY) {
			// Refused as sent (a frame the relay doesn't take): the same frame would be refused again.
			this.status = 'failed';
			this.failure = reason === '' ? 'refused' : reason;
			return;
		}
		this.status = 'reconnecting';
		const wait = backoffMs(++this.#attempt, this.#random());
		this.#cancelRetry = this.#schedule(() => {
			this.#cancelRetry = null;
			this.#dial();
		}, wait);
	}

	async #handle(event: LiveEvent, current: () => boolean): Promise<void> {
		switch (event.type) {
			case 'message': {
				const opened = await this.#opened(event.message);
				if (opened === null || !current()) return;
				const loading = this.#incoming.get(opened.topicId);
				if (loading !== undefined) {
					loading.set(opened.id, opened);
					return;
				}
				const shown = this.#shown.get(opened.topicId);
				if (shown === undefined) return;
				shown.set(opened.id, opened);
				this.#publish();
				return;
			}
			case 'removed':
				this.#remove(event.topic_id, event.id);
				return;
			case 'synced': {
				const loaded = this.#incoming.get(event.topic_id);
				if (loaded === undefined) return;
				this.#incoming.delete(event.topic_id);
				this.#shown.set(event.topic_id, loaded);
				this.#attempt = 0;
				const loading = new Set(this.loadingTopics);
				loading.delete(event.topic_id);
				this.loadingTopics = loading;
				if (loading.size === 0) this.loaded = true;
				const refused = new Map(this.refusedTopics);
				refused.delete(event.topic_id);
				this.refusedTopics = refused;
				this.#publish();
				this.#primed.add(event.topic_id);
				return;
			}
			case 'pong':
				return;
			case 'error': {
				if (!this.#topics.has(event.topic_id)) return;
				this.#incoming.delete(event.topic_id);
				this.#shown.delete(event.topic_id);
				const loading = new Set(this.loadingTopics);
				loading.delete(event.topic_id);
				this.loadingTopics = loading;
				if (loading.size === 0) this.loaded = true;
				this.refusedTopics = new Map([...this.refusedTopics, [event.topic_id, event.error]]);
				this.#publish();
				return;
			}
		}
	}

	/** The message opened with its topic's key; null for a topic this inbox doesn't follow, or a message the key can't open. */
	async #opened(message: RelayMessage): Promise<InboxMessage | null> {
		const topic = this.#topics.get(message.topic_id);
		if (topic === undefined) return null;
		try {
			const payload = await this.#open(topic.private_key, message.topic_id, message.ciphertext);
			return {
				id: message.id,
				topicId: message.topic_id,
				createdAtMs: message.created_at_ms,
				priority: message.priority,
				payload
			};
		} catch {
			// Anyone with the publish key can send to a topic: what this key can't open (garbage, a newer format) isn't shown.
			return null;
		}
	}

	#remove(topicId: string, id: string): void {
		this.#incoming.get(topicId)?.delete(id);
		if (this.#shown.get(topicId)?.delete(id) === true) this.#publish();
	}

	#forget(topicId: string): void {
		this.#primed.delete(topicId);
		this.#shown.delete(topicId);
		this.#incoming.delete(topicId);
		const loading = new Set(this.loadingTopics);
		if (loading.delete(topicId)) this.loadingTopics = loading;
		const refused = new Map(this.refusedTopics);
		if (refused.delete(topicId)) this.refusedTopics = refused;
	}

	/** Rebuilds the list, newest first. */
	#publish(): void {
		const all: InboxMessage[] = [];
		for (const topic of this.#shown.values()) all.push(...topic.values());
		all.sort((a, b) => b.createdAtMs - a.createdAtMs || (a.id < b.id ? 1 : a.id > b.id ? -1 : 0));
		this.messages = all;

		const ids = new Set(all.map((m) => m.id));
		const unseen = new Set([...this.unseen].filter((id) => ids.has(id)));
		for (const m of all) if (!this.#known.has(m.id) && this.#primed.has(m.topicId)) unseen.add(m.id);
		this.#known = ids;
		if (unseen.size !== this.unseen.size || [...unseen].some((id) => !this.unseen.has(id))) this.unseen = unseen;
	}
}
