/* eslint-disable svelte/prefer-svelte-reactivity -- The inbox works on plain maps and sets of its own and hands the page fresh
   immutable copies through $state.raw, once per change: reactive collections would track every one of thousands of entries. */
import { ApiError, type HistoryPage, type HistoryQuery, type NumberedMessage } from '$lib/api/client';
import { ServerClock } from '$lib/api/serverClock';
import {
	EVERYTHING,
	hasExpired,
	type CacheFilter,
	type CacheWrite,
	type Change,
	type Expiry,
	type MessageCache
} from './cache';
import { backoffMs, followFrame, Heartbeat, parseLiveEvent, pingFrame, type Connect, type LiveSocket } from './live';

// The account's messages as ciphertext: what the relay holds, kept in the browser's cache and current over one account connection
// that follows the account by its cursor (docs/PROTOCOL.md §3, Sync and History). The inbox never opens a message: the lists that
// show them do (`feed.svelte.ts`), a page at a time, so nothing is decrypted all at once and nothing decrypted is stored.
//
// Starting: the cache gives the cursor; an empty one is filled with the newest page of history first, which comes with the cursor
// to carry on from, so the whole history is never fetched up front. Then the connection subscribes with `since`: the relay replays
// what changed since (new messages, removals, topics gone), each change is written to the cache with the cursor, and from `synced`
// on it streams changes as they happen. A dropped connection resumes from the cursor; one the relay can no longer serve
// (`cursor_expired`) drops the cache and starts over. The relay is the authority on what exists (a message goes when it says so),
// with one exception that holds offline too: a message's time to live (docs/PROTOCOL.md §3, Sync, Expiry on the client). When its
// `expires_at_ms` passes by the server's clock it leaves every list, count and badge, as if the relay had removed it; the cache
// deletes it once the relay's `removed` comes or, while not connected, a day later, so a clock set wrong can't destroy what the
// relay still holds. A timer wakes for the next one due, not on a fixed poll.

/**
 * `idle` before [Inbox.start]; `connecting` on the way to the first connection; `live` while connected; `reconnecting` while waiting
 * to connect again; `failed` when the relay refused the connection in a way retrying won't fix.
 */
export type InboxStatus = 'idle' | 'connecting' | 'live' | 'reconnecting' | 'failed';

/** What the inbox tells the lists that show it; each happens after the cache has it. */
export type InboxEvent =
	/** New messages, oldest first. */
	| { type: 'added'; messages: readonly NumberedMessage[] }
	/** Messages the relay no longer holds, and topics that left the account (by topic id, the `seq` it left at). */
	| { type: 'removed'; ids: ReadonlySet<string>; topics: ReadonlyMap<string, number> }
	/** The cache was filled afresh (the first page of a new cache, or after an expired cursor): read it again from the top. */
	| { type: 'reset' };

/** A page of messages for a list, newest first, and whether older ones are left. */
export interface InboxPage {
	readonly messages: readonly NumberedMessage[];
	readonly more: boolean;
}

/** How many messages a page holds, from the cache or the server. */
export const PAGE_SIZE = 50;

/** How long an expired message stays in the cache, hidden, unless the relay's `removed` comes first. */
export const EXPIRY_GRACE_MS = 24 * 60 * 60 * 1000;

/** How far the measured clock offset moves before it's written again: each answer's differs by a few milliseconds. */
const OFFSET_SAVE_STEP_MS = 1000;

/** The longest a browser timer waits (about 24.8 days); a later expiry is checked again then. */
const MAX_TIMER_MS = 2 ** 31 - 1;

export interface InboxOptions {
	connect: Connect;
	/** Reads a page of history from the server (`GET /v1/account/messages`). */
	history: (token: string, query: HistoryQuery) => Promise<HistoryPage>;
	cache: MessageCache;
	/** Runs [run] after [ms]; gives a function that cancels it. */
	schedule?: (run: () => void, ms: number) => () => void;
	/** The time in milliseconds, for the heartbeat. */
	now?: () => number;
	/** The server's time, to judge expiry by; the device's own clock unless given. */
	clock?: ServerClock;
	random?: () => number;
	/** The relay refused the token: the session has ended (revoked, or the account recovered elsewhere). */
	onSessionEnded?: () => void;
	/** The relay closed the connection with `update_required`: this page is older than the server wants. */
	onUpdateRequired?: () => void;
	/**
	 * Messages came on the connection for topics the vault doesn't have, which means the vault changed: a topic made on another
	 * device arrives before this browser's copy names it (docs/PROTOCOL.md §3, Sync). Told once per topic until the connection drops.
	 */
	onUnknownTopics?: (topicIds: readonly string[]) => void;
}

const defaultSchedule = (run: () => void, ms: number) => {
	const timer = setTimeout(run, ms);
	return () => clearTimeout(timer);
};

/** The close code and reason a refused connection gets (docs/PROTOCOL.md §3). */
const POLICY = 1008;
/** What the browser reports for a connection that ended without a close frame. */
const ABNORMAL = 1006;

/** One step of the queue the connection's frames go through: a change, or the end of the replay. */
type Step = { change: Change } | { synced: number };

export class Inbox {
	status = $state<InboxStatus>('idle');
	/** Why the connection [failed], as the relay's close reason. */
	failure = $state<string | null>(null);
	/** Whether the cache holds the newest page, so a list can read it; stays true while the connection is down. */
	ready = $state(false);
	/** Whether the replay since the cursor has been applied once since [start]: what's on screen is current. */
	loaded = $state(false);
	/**
	 * Messages that arrived since the inbox was last looked at ([markSeen]), by id, with their topic: new ones on the live connection,
	 * and ones a reconnect found. What was stored before [start] isn't new; nothing about what was read is kept anywhere.
	 */
	unseen = $state.raw<ReadonlyMap<string, string>>(new Map());
	/** Topics still in the vault that left the account on the server (unregistered on another device). */
	refusedTopics = $state.raw<ReadonlySet<string>>(new Set());

	readonly #connect: Connect;
	readonly #history: (token: string, query: HistoryQuery) => Promise<HistoryPage>;
	readonly #cache: MessageCache;
	readonly #schedule: (run: () => void, ms: number) => () => void;
	readonly #now: () => number;
	readonly #clock: ServerClock;
	readonly #random: () => number;
	readonly #onSessionEnded: () => void;
	readonly #onUpdateRequired: () => void;
	readonly #onUnknownTopics: (topicIds: readonly string[]) => void;

	#token: string | null = null;
	#account: string | null = null;
	/** The vault's topic ids. */
	#topics = new Set<string>();
	#cursor: number | null = null;
	/** Messages removed since [start]: a history page read before the removal mustn't bring one back. */
	#gone = new Set<string>();
	/** Topics that left the account since [start], with the `seq` they left at: their older messages are gone too. */
	#goneTopics = new Map<string, number>();
	/**
	 * Topics not in the vault that [InboxOptions.onUnknownTopics] was told of since the connection last dropped: after a drop it's
	 * asked again for those still unknown, so a vault fetch that failed is tried again, yet never once per message.
	 */
	#askedFor = new Set<string>();
	#listeners = new Set<(event: InboxEvent) => void>();
	#socket: LiveSocket | null = null;
	#heartbeat: Heartbeat | null = null;
	/** Which start or connection is current: work for an older one is dropped. */
	#generation = 0;
	#attempt = 0;
	#cancelRetry: (() => void) | null = null;
	/** The replay is under way: its new messages are told at `synced`, at once, rather than one by one. */
	#replaying = false;
	#replayed: NumberedMessage[] = [];
	/** Steps waiting to be written, and whether a write of them is under way. */
	#steps: Step[] = [];
	#draining = false;
	/** Every cache write, one after another, so a history page and a removal never cross. */
	#writes: Promise<void> = Promise.resolve();
	/** Which start is current, for work that outlives a connection (the expiry timer); only [stop] moves it on. */
	#started = 0;
	/** When the expiry timer fires, and how to cancel it; null with no timer. */
	#expiry: { at: number; cancel: () => void } | null = null;
	/** The clock offset last written to the cache. */
	#savedOffset: number | null = null;

	constructor(options: InboxOptions) {
		this.#connect = options.connect;
		this.#history = options.history;
		this.#cache = options.cache;
		this.#schedule = options.schedule ?? defaultSchedule;
		this.#now = options.now ?? Date.now;
		this.#clock = options.clock ?? new ServerClock();
		this.#random = options.random ?? Math.random;
		this.#onSessionEnded = options.onSessionEnded ?? (() => undefined);
		this.#onUpdateRequired = options.onUpdateRequired ?? (() => undefined);
		this.#onUnknownTopics = options.onUnknownTopics ?? (() => undefined);
	}

	/** Opens [accountId]'s cache and follows the account with [token]. With the token it already has, only the topics change. */
	start(token: string, accountId: string, topicIds: readonly string[]): void {
		if (token === this.#token) {
			this.setTopics(topicIds);
			return;
		}
		this.stop();
		this.#token = token;
		this.#account = accountId;
		this.#topics = new Set(topicIds);
		this.status = 'connecting';
		void this.#begin(this.#generation);
	}

	/** The vault's topics changed: one no longer there isn't reported as refused. */
	setTopics(topicIds: readonly string[]): void {
		this.#topics = new Set(topicIds);
		const refused = new Set([...this.refusedTopics].filter((id) => this.#topics.has(id)));
		if (refused.size !== this.refusedTopics.size) this.refusedTopics = refused;
	}

	/** Disconnects and forgets what's on screen, keeping the cache: locking. */
	stop(): void {
		this.#generation++;
		this.#started++;
		this.#cancelRetry?.();
		this.#cancelRetry = null;
		this.#heartbeat?.stop();
		this.#heartbeat = null;
		this.#disarm();
		this.#socket?.close();
		this.#socket = null;
		this.#token = null;
		this.#account = null;
		this.#topics = new Set();
		this.#cursor = null;
		this.#gone = new Set();
		this.#goneTopics = new Map();
		this.#askedFor = new Set();
		this.#attempt = 0;
		this.#replaying = false;
		this.#replayed = [];
		this.#steps = [];
		this.status = 'idle';
		this.failure = null;
		this.ready = false;
		this.loaded = false;
		this.unseen = new Map();
		this.refusedTopics = new Set();
	}

	/** Stops and deletes the cache: signing out, or leaving the account from the lock screen. */
	async forget(): Promise<void> {
		this.stop();
		const writes = this.#writes;
		this.#writes = Promise.resolve();
		await writes.catch(() => undefined);
		await this.#cache.destroy().catch(() => undefined);
	}

	/** While waiting to reconnect, tries now (the browser says it's back online, say). */
	retryNow(): void {
		if (this.status !== 'reconnecting') return;
		this.#cancelRetry?.();
		this.#cancelRetry = null;
		if (this.#cursor === null) void this.#begin(this.#generation);
		else this.#dial();
	}

	/**
	 * The tab is visible again, perhaps after a long while hidden (or asleep): a connection that looks live is checked at once, and
	 * one waiting to reconnect tries now.
	 */
	wake(): void {
		if (this.status === 'live') this.#heartbeat?.wake();
		else this.retryNow();
		// A timer can sleep with the computer: what fell due meanwhile goes now.
		if (this.ready) void this.#expireDue(this.#started);
	}

	/**
	 * The relay said, outside the connection, that it doesn't hold this message (a delete answered `404 not_found`): drop it, as a
	 * `removed` event would.
	 */
	gone(topicId: string, id: string): void {
		this.#gone.add(id);
		this.#dropUnseen(new Set([id]), new Map());
		this.#tell({ type: 'removed', ids: new Set([id]), topics: new Map() });
		void this.#write(() => ({ changes: [{ type: 'removed', id, topic_id: topicId, seq: 0 }] }));
	}

	/** The inbox is being looked at: nothing on it is new any more. */
	markSeen(): void {
		if (this.unseen.size > 0) this.unseen = new Map();
	}

	/** Hears every event from now on; gives a function that stops it. */
	listen(listener: (event: InboxEvent) => void): () => void {
		this.#listeners.add(listener);
		return () => this.#listeners.delete(listener);
	}

	/** Whether the relay removed this message since [start]. */
	isGone(id: string, topicId: string, seq: number): boolean {
		const left = this.#goneTopics.get(topicId);
		return this.#gone.has(id) || (left !== undefined && seq < left);
	}

	/** Gone from the relay, or expired by its clock. */
	#isGone(m: NumberedMessage): boolean {
		return this.isGone(m.id, m.topic_id, m.seq) || hasExpired(m, this.#clock.now());
	}

	/**
	 * The page of messages matching [filter] numbered below [before] (the newest when null): from the cache as far as it's known to
	 * be complete, then from the server, whose answer is cached for next time.
	 */
	async page(filter: CacheFilter, before: number | null): Promise<InboxPage> {
		const token = this.#token;
		if (token === null) throw new ApiError(401, 'invalid_token', 'Not signed in');
		// One more than a page says whether there's anything after it.
		const cached = await this.#cache.page(filter, before, PAGE_SIZE + 1, this.#clock.now());
		if (cached.messages.length > PAGE_SIZE) return { messages: cached.messages.slice(0, PAGE_SIZE), more: true };
		if (cached.floor === 0) return { messages: cached.messages, more: false };
		// A whole page cached: the server is asked for what's below it only when the reader gets there.
		if (cached.messages.length === PAGE_SIZE) return { messages: cached.messages, more: true };
		// Below the floor the cache may have gaps: what's older comes from the server, from the floor down.
		const below = cached.floor === null || (before !== null && before < cached.floor) ? before : cached.floor;
		let page: HistoryPage;
		try {
			page = await this.#history(token, {
				before: below,
				limit: PAGE_SIZE,
				topic: filter.topic,
				minPriority: filter.minPriority
			});
		} catch (error) {
			// A topic of the vault the account no longer holds on the server: name it, as a `topic_removed` would.
			if (error instanceof ApiError && error.code === 'unknown_topic' && filter.topic !== null)
				this.#refuse(new Map([[filter.topic, 0]]), []);
			throw error;
		}
		const last = page.messages.at(-1);
		// The page joins what's complete only when it starts where that ends.
		const joins = cached.floor !== null && below === cached.floor;
		await this.#write(() => ({
			page: page.messages.filter((m) => !this.#isGone(m)),
			floor: joins ? { filter, seq: page.more && last !== undefined ? last.seq : 0 } : undefined
		}));
		const messages = [...cached.messages, ...page.messages].filter((m) => !this.#isGone(m));
		this.#arm(messages);
		this.#askForVault(page.messages.filter((m) => !this.#isGone(m)));
		return { messages, more: page.more };
	}

	/** The cached messages with these ids that the relay still holds: to open a page again. */
	async read(ids: readonly string[]): Promise<NumberedMessage[]> {
		return (await this.#cache.get(ids)).filter((m) => !this.#isGone(m));
	}

	/** Resolves once every frame received so far has been written and told; for tests. */
	async settled(): Promise<void> {
		for (;;) {
			const writes = this.#writes;
			await writes;
			if (writes === this.#writes && !this.#draining && this.#steps.length === 0) return;
		}
	}

	/** Reads the cursor, filling an empty cache with the newest page first, then connects. */
	async #begin(generation: number): Promise<void> {
		const current = () => generation === this.#generation;
		const token = this.#token;
		const account = this.#account;
		if (token === null || account === null) return;
		try {
			let cursor = await this.#cache.open(account);
			this.#clock.restore(await this.#cache.clockOffset());
			this.#savedOffset = null;
			if (cursor === null) {
				const page = await this.#history(token, { ...EVERYTHING, before: null, limit: PAGE_SIZE });
				if (!current()) return;
				const last = page.messages.at(-1);
				await this.#write(() => ({
					page: page.messages,
					cursor: page.cursor,
					floor: { filter: EVERYTHING, seq: page.more && last !== undefined ? last.seq : 0 }
				}));
				cursor = page.cursor;
				this.#askForVault(page.messages.filter((m) => !this.#isGone(m)));
			}
			if (!current()) return;
			// What expired while the app was closed goes before anything is shown.
			await this.#expireDue(this.#started);
			if (!current()) return;
			this.#cursor = cursor;
			this.ready = true;
			this.#tell({ type: 'reset' });
			this.#dial();
		} catch (error) {
			if (!current()) return;
			if (error instanceof ApiError && error.code === 'invalid_token') {
				this.stop();
				this.#onSessionEnded();
				return;
			}
			this.#retryLater(() => void this.#begin(this.#generation));
		}
	}

	#dial(): void {
		const generation = ++this.#generation;
		const current = () => generation === this.#generation;
		this.#socket = this.#connect({
			open: () => {
				if (!current() || this.#token === null || this.#cursor === null) return;
				this.status = 'live';
				this.#replaying = true;
				this.#replayed = [];
				this.#socket?.send(followFrame(this.#token, this.#cursor));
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
				if (event === null || event.type === 'pong') return;
				this.#steps.push(event.type === 'synced' ? { synced: event.seq } : { change: event });
				void this.#drain(current);
			},
			close: (code, reason) => {
				if (current()) this.#closed(code, reason);
			}
		});
	}

	/** The heartbeat went unanswered: the connection is dead though never closed. Drop it and reconnect as after any drop. */
	#dead(): void {
		this.#generation++;
		this.#socket?.close();
		this.#closed(ABNORMAL, '');
	}

	#closed(code: number, reason: string): void {
		this.#askedFor = new Set();
		this.#heartbeat?.stop();
		this.#heartbeat = null;
		this.#socket = null;
		this.#steps = [];
		this.#replaying = false;
		if (code === POLICY && reason === 'invalid_token') {
			this.stop();
			this.#onSessionEnded();
			return;
		}
		if (code === POLICY && reason === 'cursor_expired') {
			// The relay can't say what changed since this cursor: drop the cache and start over from the newest page. What's on
			// screen stays until that's in, so nothing flickers.
			this.#cursor = null;
			this.status = 'connecting';
			const generation = ++this.#generation;
			void this.#write(() => 'clear').then(() => this.#begin(generation));
			return;
		}
		// An old page: the app reloads it. Were that not possible, it's a refusal like the one below.
		if (code === POLICY && reason === 'update_required') this.#onUpdateRequired();
		if (code === POLICY) {
			// Refused as sent (a frame the relay doesn't take): the same frame would be refused again.
			this.status = 'failed';
			this.failure = reason === '' ? 'refused' : reason;
			return;
		}
		this.#retryLater(() => this.#dial());
	}

	#retryLater(again: () => void): void {
		this.status = 'reconnecting';
		const wait = backoffMs(++this.#attempt, this.#random());
		this.#cancelRetry = this.#schedule(() => {
			this.#cancelRetry = null;
			again();
		}, wait);
	}

	/** Writes the waiting steps to the cache, all at once, then tells the lists. */
	async #drain(current: () => boolean): Promise<void> {
		if (this.#draining) return;
		this.#draining = true;
		try {
			while (this.#steps.length > 0 && current()) {
				const steps = this.#steps;
				this.#steps = [];
				await this.#apply(steps, current);
			}
		} finally {
			this.#draining = false;
		}
	}

	async #apply(steps: readonly Step[], current: () => boolean): Promise<void> {
		const changes: Change[] = [];
		let cursor = this.#cursor;
		let synced = false;
		for (const step of steps) {
			if ('synced' in step) {
				cursor = Math.max(cursor ?? 0, step.synced);
				synced = true;
			} else {
				changes.push(step.change);
				cursor = step.change.type === 'message' ? step.change.message.seq : step.change.seq;
			}
		}
		const removed = new Set<string>();
		const topics = new Map<string, number>();
		const added: NumberedMessage[] = [];
		for (const change of changes) {
			if (change.type === 'removed') {
				removed.add(change.id);
				this.#gone.add(change.id);
			} else if (change.type === 'topic_removed') {
				topics.set(change.topic_id, change.seq);
				this.#goneTopics.set(change.topic_id, change.seq);
			} else {
				added.push(change.message);
			}
		}
		const kept = added.filter((m) => !this.#isGone(m));
		this.#arm(kept);
		const writing = cursor;
		await this.#write(() => (writing === null ? { changes } : { changes, cursor: writing }));
		if (!current()) return;
		this.#cursor = cursor;
		this.#refuse(topics, kept);
		this.#askForVault(kept);

		if (removed.size > 0 || topics.size > 0) {
			this.#dropUnseen(removed, topics);
			this.#tell({ type: 'removed', ids: removed, topics });
		}
		if (this.#replaying) {
			this.#replayed = this.#replayed.filter((m) => !this.#isGone(m)).concat(kept);
		} else if (kept.length > 0) {
			this.#addUnseen(kept);
			this.#tell({ type: 'added', messages: kept });
		}
		if (synced) {
			const replayed = this.#replayed;
			this.#replaying = false;
			this.#replayed = [];
			this.#attempt = 0;
			// What a reconnect finds arrived while the connection was down: new. What the first replay finds was already stored.
			if (this.loaded) this.#addUnseen(replayed);
			this.loaded = true;
			if (replayed.length > 0) this.#tell({ type: 'added', messages: replayed });
		}
	}

	/** Queues a cache write after every earlier one; [build] runs when its turn comes, so it sees every removal before it. */
	#write(build: () => CacheWrite | 'clear'): Promise<void> {
		const next = this.#writes.then(async () => {
			const write = build();
			if (write === 'clear') {
				await this.#cache.clear();
				this.#savedOffset = null;
				return;
			}
			const offset = this.#clock.measured ? this.#clock.offsetMs : null;
			const saved = this.#savedOffset;
			if (offset === null || (saved !== null && Math.abs(offset - saved) < OFFSET_SAVE_STEP_MS)) {
				await this.#cache.write(write);
				return;
			}
			await this.#cache.write({ ...write, clockOffsetMs: offset });
			this.#savedOffset = offset;
		});
		// One failed write (storage full, say) doesn't stop the ones after it; what it would have kept is fetched again.
		this.#writes = next.catch(() => undefined);
		return next;
	}

	/**
	 * Hides what has expired by the server's clock (told as a removal, so every list, count and badge drops it), deletes what
	 * expired over [EXPIRY_GRACE_MS] ago, and sets the timer for the next one due. Connected, it deletes nothing: the relay's
	 * `removed` is on its way, and the clock's offset, measured only on HTTP answers, may be stale after the device's clock jumped.
	 */
	async #expireDue(started: number): Promise<void> {
		this.#disarm();
		const now = this.#clock.now();
		const deleteBy = this.status === 'live' ? null : now - EXPIRY_GRACE_MS;
		const run = this.#writes.then(() => this.#cache.expire(now, deleteBy));
		this.#writes = run.then(
			() => undefined,
			() => undefined
		);
		let expiry: Expiry;
		try {
			expiry = await run;
		} catch {
			// The cache couldn't be read (storage gone): what expired still leaves the screen when the relay removes it.
			return;
		}
		if (started !== this.#started) return;
		const { due, next } = expiry;
		const fresh = due.filter((id) => !this.#gone.has(id));
		if (fresh.length > 0) {
			const ids = new Set(fresh);
			for (const id of ids) this.#gone.add(id);
			this.#dropUnseen(ids, new Map());
			this.#tell({ type: 'removed', ids, topics: new Map() });
		}
		if (next !== null) this.#armAt(next);
	}

	/** Makes sure the timer wakes by the earliest expiry of [messages]. */
	#arm(messages: readonly NumberedMessage[]): void {
		if (this.#token === null) return;
		for (const m of messages) if (m.expires_at_ms !== undefined) this.#armAt(m.expires_at_ms);
	}

	#armAt(at: number): void {
		if (this.#expiry !== null && this.#expiry.at <= at) return;
		this.#expiry?.cancel();
		const started = this.#started;
		// A moment after it's due, so the message has expired by then whichever way the clock rounds.
		const wait = Math.min(Math.max(0, at - this.#clock.now()) + 1, MAX_TIMER_MS);
		this.#expiry = {
			at,
			cancel: this.#schedule(() => {
				this.#expiry = null;
				void this.#expireDue(started);
			}, wait)
		};
	}

	#disarm(): void {
		this.#expiry?.cancel();
		this.#expiry = null;
	}

	#tell(event: InboxEvent): void {
		for (const listener of this.#listeners) listener(event);
	}

	/** A topic that left the account while still in the vault is refused; one that has messages again is back. */
	#refuse(left: ReadonlyMap<string, number>, added: readonly NumberedMessage[]): void {
		const refused = new Set(this.refusedTopics);
		for (const id of left.keys()) if (this.#topics.has(id)) refused.add(id);
		for (const m of added) refused.delete(m.topic_id);
		if (refused.size !== this.refusedTopics.size || [...refused].some((id) => !this.refusedTopics.has(id)))
			this.refusedTopics = refused;
	}

	/** Tells of the topics of [messages] the vault doesn't have, each once, apart from the connection so it never holds it up. */
	#askForVault(messages: readonly NumberedMessage[]): void {
		const unknown = [...new Set(messages.map((m) => m.topic_id))].filter(
			(id) => !this.#topics.has(id) && !this.#askedFor.has(id)
		);
		if (unknown.length === 0) return;
		for (const id of unknown) this.#askedFor.add(id);
		this.#onUnknownTopics(unknown);
	}

	#addUnseen(messages: readonly NumberedMessage[]): void {
		if (messages.length === 0) return;
		const unseen = new Map(this.unseen);
		for (const m of messages) unseen.set(m.id, m.topic_id);
		this.unseen = unseen;
	}

	#dropUnseen(ids: ReadonlySet<string>, topics: ReadonlyMap<string, number>): void {
		const unseen = new Map([...this.unseen].filter(([id, topic]) => !ids.has(id) && !topics.has(topic)));
		if (unseen.size !== this.unseen.size) this.unseen = unseen;
	}
}
