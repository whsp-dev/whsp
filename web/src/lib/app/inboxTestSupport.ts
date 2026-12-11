import { ApiError, type HistoryPage, type HistoryQuery, type NumberedMessage } from '$lib/api/client';
import type { ServerClock } from '$lib/api/serverClock';
import { seal, type NotificationInput, type TopicKeyPair } from '$lib/crypto';
import { MemoryCache, type CacheFilter, type CacheWrite, type MessageCache } from './cache';
import { Inbox } from './inbox.svelte';
import type { LiveHandlers } from './live';

// What the inbox and feed tests share: a relay that numbers an account's changes and answers history pages as the server does
// (docs/PROTOCOL.md §3, Sync and History), the account socket played by hand, and timers that run when the test says.

/** One connection the inbox opened: what it sent, and a way to play the relay's side. */
export class FakeSocket {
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

let time = 1_800_000_000_000;

/** The account's side of the relay: stored messages numbered by change, and the history route over them. */
export class FakeRelay {
	/** What's stored, by id. */
	readonly stored = new Map<string, NumberedMessage>();
	/** The account's newest change. */
	seq = 0;
	/** Every history page asked for. */
	readonly asked: HistoryQuery[] = [];
	/** The next history answer fails with this. */
	failNext: ApiError | null = null;
	#gate: Promise<void> | null = null;

	/** History answers are read when asked but held back until the function this gives is called: a slow network. */
	hold(): () => void {
		let release: () => void = () => undefined;
		this.#gate = new Promise((resolve) => (release = resolve));
		return () => {
			this.#gate = null;
			release();
		};
	}

	/** Stores a message sealed for [keys], as a publish would: the next change. */
	async publish(
		keys: TopicKeyPair,
		payload: NotificationInput,
		priority = 3,
		expiresAtMs?: number
	): Promise<NumberedMessage> {
		const seq = ++this.seq;
		const message: NumberedMessage = {
			id: `m${String(seq)}`,
			topic_id: keys.topicId,
			version: 1,
			ciphertext: await seal(keys.publicKey, { title: null, ...payload, priority }),
			created_at_ms: time++,
			priority,
			seq
		};
		if (expiresAtMs !== undefined) message.expires_at_ms = expiresAtMs;
		this.stored.set(message.id, message);
		return message;
	}

	/** Removes a stored message: the next change, as the event the socket would send. */
	remove(id: string): { type: 'removed'; id: string; topic_id: string; seq: number } {
		const message = this.stored.get(id);
		if (message === undefined) throw new Error(`no message ${id}`);
		this.stored.delete(id);
		return { type: 'removed', id, topic_id: message.topic_id, seq: ++this.seq };
	}

	readonly history = (_token: string, query: HistoryQuery): Promise<HistoryPage> => {
		this.asked.push(query);
		const failure = this.failNext;
		if (failure !== null) {
			this.failNext = null;
			return Promise.reject(failure);
		}
		const matching = [...this.stored.values()]
			.filter(
				(m) =>
					(query.before === null || m.seq < query.before) &&
					(query.topic === null || m.topic_id === query.topic) &&
					m.priority >= query.minPriority
			)
			.sort((a, b) => b.seq - a.seq);
		const answer = { messages: matching.slice(0, query.limit), cursor: this.seq, more: matching.length > query.limit };
		const gate = this.#gate;
		return gate === null ? Promise.resolve(answer) : gate.then(() => answer);
	};
}

/** The event the account socket sends for a stored message. */
export function messageEvent(message: NumberedMessage): object {
	return { type: 'message', ...message };
}

interface Timer {
	ms: number;
	run: () => void;
	cancelled: boolean;
	ran: boolean;
}

/** Lets every promise and timer of zero that's ready run. */
export async function idle(): Promise<void> {
	for (let i = 0; i < 20; i++) await new Promise((resolve) => setTimeout(resolve, 0));
}

/**
 * [cache] as a test looks into it: as the account it last opened (`acct-1` until then), stamped with the cache's epoch as it is
 * at each call, so it never reads or writes as a stale tab.
 */
export function peek(cache: MessageCache) {
	let account = 'acct-1';
	const stamp = async () => (await cache.open(account)).stamp;
	return {
		raw: cache,
		async open(id: string) {
			account = id;
			return (await cache.open(id)).cursor;
		},
		write: async (write: CacheWrite) => cache.write(await stamp(), write),
		page: async (filter: CacheFilter, before: number | null, limit: number, now?: number) =>
			cache.page(await stamp(), filter, before, limit, now),
		get: async (ids: readonly string[]) => cache.get(await stamp(), ids),
		expire: async (now: number, deleteBy: number | null) => cache.expire(await stamp(), now, deleteBy),
		clockOffset: () => cache.clockOffset(),
		destroy: () => cache.destroy()
	};
}

/**
 * An inbox on [relay] whose connections are fake and whose timers run when the test says: [waits] are the waits before
 * reconnecting, which start while it is `reconnecting`, and [beats] every other (the heartbeat's, and expiry's), by how long each
 * waits. [serverClock] judges expiry; the device's clock unless given.
 */
export function harness(relay = new FakeRelay(), cache: MessageCache = new MemoryCache(), serverClock?: ServerClock) {
	const sockets: FakeSocket[] = [];
	const waits: Timer[] = [];
	const beats: Timer[] = [];
	const clock = { now: 0 };
	let ended = 0;
	let outdated = 0;
	const unknownTopics: string[][] = [];
	const suspected: string[][] = [];
	let startedOver = 0;
	const inbox: Inbox = new Inbox({
		connect: (handlers) => {
			const socket = new FakeSocket(handlers);
			sockets.push(socket);
			return socket;
		},
		history: relay.history,
		cache,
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
		...(serverClock === undefined ? {} : { clock: serverClock }),
		random: () => 0.5,
		onSessionEnded: () => ended++,
		onUpdateRequired: () => outdated++,
		onUnknownTopics: (ids) => unknownTopics.push([...ids]),
		onTopicsSuspected: (ids) => suspected.push([...ids]),
		onStartedOver: () => startedOver++
	});
	const last = () => {
		const socket = sockets.at(-1);
		if (socket === undefined) throw new Error('no socket yet');
		return socket;
	};
	return {
		inbox,
		relay,
		cache: peek(cache),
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
		outdated: () => outdated,
		/** Each time the inbox told of topics the vault doesn't have, which. */
		unknownTopics,
		/** Each time the inbox told of topics the relay said left the account, which. */
		suspected,
		/** How many times the inbox started over (its cursor expired). */
		startedOver: () => startedOver,
		last,
		/** Starts the inbox and waits for its connection, then opens it: the relay has the subscribe frame. */
		connect: async (token = 'whsp_tok_x', account = 'acct-1', topics: readonly string[] = []) => {
			const before = sockets.length;
			inbox.start(token, account, topics);
			await idle();
			if (sockets.length === before) throw new Error('the inbox did not connect');
			last().handlers.open();
			return last();
		},
		/** The relay replays [events] and says `synced` at its newest change; then everything is written and told. */
		replay: async (...events: object[]) => {
			for (const event of events) last().event(event);
			last().event({ type: 'synced', seq: relay.seq });
			await inbox.settled();
		}
	};
}
