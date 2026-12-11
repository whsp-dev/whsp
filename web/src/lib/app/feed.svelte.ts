/* eslint-disable svelte/prefer-svelte-reactivity -- The feed works on plain maps and sets of its own and hands the page fresh
   immutable copies through $state.raw, once per change: reactive collections would track every entry. */
import type { NumberedMessage } from '$lib/api/client';
import { open, type NotificationPayload } from '$lib/crypto';
import { m } from '$lib/paraglide/messages';
import { EVERYTHING, matchesFilter, type CacheFilter } from './cache';
import { PAGE_SIZE, type Inbox, type InboxEvent, type InboxPage } from './inbox.svelte';
import { matchesSearch, searchTerms } from './search';

// One list of messages on screen, opened a page at a time (docs/MOBILE.md, decision 10): the newest page first, from the cache, and
// the next older one only when asked (the reader scrolled near the end). Nothing is decrypted all at once. A page far off screen
// can be released, dropping its plaintext, and restored from the cache when it comes near again, so a long scroll doesn't grow
// without bound. The topic and priority filters are the server's, so a filtered list pages the same way; the text search runs here,
// over opened pages, and carries on through older ones a page at a time until it reaches the end, is stopped, or has found so much
// that it waits to be asked (SEARCH_MATCHES).

/** A message as the list shows it: what the relay knows of it, and what only the topic's key opens. */
export interface InboxMessage {
	readonly id: string;
	readonly topicId: string;
	readonly seq: number;
	readonly createdAtMs: number;
	/** When the relay removes it, by the server's clock; null for one cached before the field (docs/PROTOCOL.md §3, Sync). */
	readonly expiresAtMs: number | null;
	readonly priority: number;
	readonly payload: NotificationPayload;
}

/** What the list knows of a message without opening it. */
export interface FeedEntry {
	readonly id: string;
	readonly topicId: string;
	readonly seq: number;
	readonly createdAtMs: number;
}

/** A page of the list, newest first: [open] while its plaintext is held, else only what the relay knows. */
export interface FeedPage {
	readonly key: number;
	readonly entries: readonly FeedEntry[];
	readonly open: boolean;
}

/** What a vault topic gives the feed: its id, the key that opens its messages, and whether it's muted: All leaves those out. */
export interface FeedTopic {
	readonly topic_id: string;
	readonly private_key: string;
	readonly muted?: boolean;
}

/**
 * The search's progress: `idle` without a query; `running` through older pages; `stopped` by the reader, or by a page that failed;
 * `paused` with {@link SEARCH_MATCHES} found; `done` at the end of the history. [searched] is how many of the messages the list shows it has looked at, [oldestMs] when the oldest of them arrived.
 */
export interface SearchProgress {
	readonly state: 'idle' | 'running' | 'stopped' | 'paused' | 'done';
	readonly searched: number;
	readonly oldestMs: number | null;
}

export interface FeedOptions {
	/** Opens a message; the real crypto unless a test says otherwise. */
	openMessage?: (privateKey: string, topicId: string, ciphertext: string) => Promise<NotificationPayload>;
	/** How many matches pause the search; {@link SEARCH_MATCHES} unless a test says otherwise. */
	searchMatches?: number;
}

/**
 * How many matches a search finds before it pauses, and again each time it's carried on: every match stays open, so one that finds
 * nearly everything would hold the whole history's plaintext. Counted between pages, so a pause comes up to a page or two over. The
 * app's `SEARCH_MATCHES`.
 */
export const SEARCH_MATCHES = 200;

const IDLE: SearchProgress = { state: 'idle', searched: 0, oldestMs: null };

export class Feed {
	/** The list, newest page first. */
	pages = $state.raw<readonly FeedPage[]>([]);
	/** The opened messages, by id: every message of an open page, and the search's matches. */
	opened = $state.raw<ReadonlyMap<string, InboxMessage>>(new Map());
	/** Whether the newest page is in. */
	ready = $state(false);
	/** Whether older messages are left to load. */
	more = $state(true);
	/** Loading the next older page; or it failed ([olderError]), and asking again retries it. */
	older = $state<'idle' | 'loading' | 'failed'>('idle');
	olderError = $state<unknown>(null);
	/** What the last page added, for a polite live region. */
	announcement = $state('');
	filter = $state.raw<CacheFilter>(EVERYTHING);
	query = $state('');
	#searchState = $state<SearchProgress['state']>('idle');
	/** Pages the current search has looked at, by key. */
	#searchedPages = $state.raw<ReadonlySet<number>>(new Set());
	/** Counted from the list as it is, so it stays true as messages arrive and leave. */
	search = $derived.by((): SearchProgress => {
		if (this.#searchState === 'idle') return IDLE;
		const looked = this.pages
			.filter((p) => this.#searchedPages.has(p.key))
			.flatMap((p) => p.entries.filter(this.#shows));
		return { state: this.#searchState, searched: looked.length, oldestMs: oldest(looked) };
	});
	/** Ids of the loaded messages that match the query, of the topics the list shows. */
	matched = $state.raw<ReadonlySet<string>>(new Set());

	readonly #inbox: Inbox;
	readonly #open: (privateKey: string, topicId: string, ciphertext: string) => Promise<NotificationPayload>;
	readonly #searchMatches: number;
	/** How many matches there may be before the search pauses. */
	#pauseAt = 0;
	#keys = new Map<string, string>();
	/** The topics All shows: the vault's unmuted ones. */
	#followed = $state.raw<ReadonlySet<string>>(new Set());
	#unlisten: (() => void) | null = null;
	/** Which list is current: a filter change or a reset starts another, and work for an older one is dropped. */
	#view = 0;
	/** Which search is current. */
	#run = 0;
	#nextKey = 0;
	/** The `before` of the next older page: the lowest `seq` read so far, null before the first page. */
	#before: number | null = null;
	/** New messages told while the newest page was on its way: added once it's in. */
	#early: NumberedMessage[] = [];
	/** The older page on its way, if any. */
	#loading: Promise<void> | null = null;
	/** The message kept in the list while its delete is confirmed ([keep]), and the removals of it held until it's let go. */
	#kept: string | null = null;
	#held: { ids: ReadonlySet<string>; topics: ReadonlyMap<string, number> }[] = [];
	/** Opening and changing the list, one step at a time: a removal never overtakes a page being opened. */
	#queue: Promise<void> = Promise.resolve();

	constructor(inbox: Inbox, options: FeedOptions = {}) {
		this.#inbox = inbox;
		this.#open = options.openMessage ?? open;
		this.#searchMatches = options.searchMatches ?? SEARCH_MATCHES;
	}

	/** Shows the inbox, opening messages with [topics]' keys. */
	start(topics: readonly FeedTopic[]): void {
		this.#hold(topics);
		this.#unlisten = this.#inbox.listen((event) => this.#heard(event));
		if (this.#inbox.ready) this.#reload();
	}

	/** Lets go: nothing more is opened or kept. */
	dispose(): void {
		this.#unlisten?.();
		this.#unlisten = null;
		this.#view++;
		this.#run++;
		this.pages = [];
		this.opened = new Map();
		this.matched = new Set();
	}

	/**
	 * The vault's topics changed: a topic new to it may have messages here already, so the list is read again. A search looks again
	 * once the list shows a topic it didn't (one unmuted), and lets go of what it found in one the list no longer shows.
	 */
	setTopics(topics: readonly FeedTopic[]): void {
		const added = topics.some((t) => !this.#keys.has(t.topic_id));
		const before = this.#followed;
		this.#hold(topics);
		if (added && this.#unlisten !== null && this.#inbox.ready) {
			this.#reload();
			return;
		}
		if (this.query === '' || this.filter.topic !== null) return;
		if ([...this.#followed].some((id) => !before.has(id))) this.#startSearch();
		else if ([...before].some((id) => !this.#followed.has(id))) this.#keepShownMatches();
	}

	#hold(topics: readonly FeedTopic[]): void {
		this.#keys = new Map(topics.map((t) => [t.topic_id, t.private_key]));
		this.#followed = new Set(topics.filter((t) => t.muted !== true).map((t) => t.topic_id));
	}

	/** Whether the list shows [m]'s topic: the one picked, muted or not, or any unmuted one. */
	readonly #shows = (m: { readonly topicId: string }): boolean =>
		this.filter.topic === null ? this.#followed.has(m.topicId) : m.topicId === this.filter.topic;

	/** Shows what matches [filter], from its newest page. */
	setFilter(filter: CacheFilter): void {
		if (filter.topic === this.filter.topic && filter.minPriority === this.filter.minPriority) return;
		this.filter = filter;
		if (this.#inbox.ready) this.#reload();
	}

	/**
	 * Loads the next older page: from the cache, then the server. After a failure, tries that page again. Asked again while a page
	 * is on its way, it gives that one.
	 */
	loadOlder(): Promise<void> {
		if (this.#loading !== null) return this.#loading;
		if (!this.more || !this.#inbox.ready) return Promise.resolve();
		const loading = this.#loadOlder();
		this.#loading = loading;
		void loading.finally(() => {
			if (this.#loading === loading) this.#loading = null;
		});
		return loading;
	}

	async #loadOlder(): Promise<void> {
		const view = this.#view;
		this.older = 'loading';
		this.olderError = null;
		let page: InboxPage;
		try {
			page = await this.#inbox.page(this.filter, this.#before);
		} catch (error) {
			if (view !== this.#view) return;
			this.older = 'failed';
			this.olderError = error;
			return;
		}
		await this.#step(async () => {
			if (view !== this.#view) return;
			const added = await this.#addPage(page, view);
			if (added === null) return;
			this.older = 'idle';
			if (!this.ready) {
				this.ready = true;
				const early = this.#early;
				this.#early = [];
				if (early.length > 0) await this.#added(early, view);
			} else {
				this.announcement = added === 0 ? m.inbox_older_none() : m.inbox_older_added({ count: added });
			}
		});
	}

	/** Drops a page's plaintext (it's far off screen); the search's matches stay. */
	release(key: number): void {
		const page = this.pages.find((p) => p.key === key);
		if (!page?.open) return;
		const opened = new Map(this.opened);
		const searching = this.query !== '';
		for (const e of page.entries) if (!(searching && this.matched.has(e.id))) opened.delete(e.id);
		this.opened = opened;
		this.pages = this.pages.map((p) => (p.key === key ? { ...p, open: false } : p));
	}

	/** Opens a released page again from the cache: it's coming back on screen. */
	restore(key: number): Promise<void> {
		const view = this.#view;
		return this.#step(async () => {
			const page = this.pages.find((p) => p.key === key);
			if (view !== this.#view || page === undefined || page.open) return;
			const messages = await this.#reopen(page);
			if (view !== this.#view) return;
			this.#holdOpen(messages);
			this.pages = this.pages.map((p) => (p.key === key ? { ...p, entries: messages.map(entry), open: true } : p));
		});
	}

	/** Searches for [query]: the matches already opened at once, then on through older pages. One without words ends the search. */
	setQuery(query: string): void {
		const terms = searchTerms(query);
		const same = terms.join(' ') === searchTerms(this.query).join(' ');
		this.query = terms.length === 0 ? '' : query.trim();
		if (same) return;
		if (terms.length > 0) {
			this.#startSearch();
			return;
		}
		this.#run++;
		this.#searchedPages = new Set();
		this.matched = new Set();
		this.#searchState = 'idle';
		this.#keepOpenPages();
	}

	/**
	 * Starts the search over: what only the last one held goes, what's open at the top of the list is searched at once, and the walk
	 * goes on from there. Open pages below a released one wait for the walk, so what's been searched never has a gap in it.
	 */
	#startSearch(): void {
		this.#keepOpenPages();
		const gap = this.pages.findIndex((p) => !p.open);
		const top = gap === -1 ? this.pages : this.pages.slice(0, gap);
		this.#searchedPages = new Set(top.map((p) => p.key));
		const messages = top.flatMap((p) => p.entries.flatMap((e) => this.opened.get(e.id) ?? []));
		this.matched = new Set(this.#matches(messages).map((m) => m.id));
		this.#pauseAt = this.#searchMatches;
		this.#searchOn();
	}

	/** Those of [messages] the search finds: of a topic the list shows, with every word. None without a search. */
	#matches(messages: readonly InboxMessage[]): InboxMessage[] {
		const terms = searchTerms(this.query);
		if (terms.length === 0) return [];
		return messages.filter((m) => this.#shows(m) && matchesSearch(m.payload, terms));
	}

	#found(matches: readonly InboxMessage[]): void {
		if (matches.length > 0) this.matched = new Set([...this.matched, ...matches.map((m) => m.id)]);
	}

	#holdOpen(messages: readonly InboxMessage[]): void {
		this.opened = new Map([...this.opened, ...messages.map((m) => [m.id, m] as const)]);
	}

	/** Lets go of every plaintext but the open pages', and [also]. */
	#keepOpenPages(also: ReadonlySet<string> = new Set()): void {
		const open = new Set(this.pages.filter((p) => p.open).flatMap((p) => p.entries.map((e) => e.id)));
		this.opened = new Map([...this.opened].filter(([id]) => open.has(id) || also.has(id)));
	}

	#keepShownMatches(): void {
		this.matched = new Set(
			[...this.matched].filter((id) => {
				const message = this.opened.get(id);
				return message !== undefined && this.#shows(message);
			})
		);
		this.#keepOpenPages(this.matched);
	}

	/** Stops the search where it is; what it found stays. */
	stopSearch(): void {
		if (this.#searchState !== 'running') return;
		this.#run++;
		this.#searchState = 'stopped';
	}

	/** Carries a stopped or paused search on through older pages, for as many matches again. */
	resumeSearch(): void {
		if (this.#searchState !== 'stopped' && this.#searchState !== 'paused') return;
		this.#pauseAt = this.matched.size + this.#searchMatches;
		this.#searchOn();
	}

	/** Resolves once every step so far is done; for tests. */
	async settled(): Promise<void> {
		for (;;) {
			const queue = this.#queue;
			await queue;
			if (queue === this.#queue && this.#loading === null) return;
			await new Promise((resolve) => setTimeout(resolve, 0));
		}
	}

	#heard(event: InboxEvent): void {
		const view = this.#view;
		switch (event.type) {
			case 'reset':
				this.#reload();
				return;
			case 'removed':
				this.#removed(event.ids, event.topics);
				return;
			case 'added':
				if (!this.ready) {
					this.#early.push(...event.messages);
					return;
				}
				void this.#step(() => this.#added(event.messages, view));
				return;
		}
	}

	/** Starts the list again from its newest page; the search, if any, starts again with it. */
	#reload(): void {
		this.#view++;
		this.#run++;
		this.#loading = null;
		this.#before = null;
		this.#early = [];
		this.#searchedPages = new Set();
		this.pages = [];
		this.opened = new Map();
		this.matched = new Set();
		this.ready = false;
		this.more = true;
		this.older = 'idle';
		this.olderError = null;
		this.#searchState = this.query === '' ? 'idle' : 'running';
		this.#pauseAt = this.#searchMatches;
		const view = this.#view;
		void this.loadOlder().then(() => {
			// Stopped, cleared or reloaded meanwhile: there's nothing to carry on.
			if (view !== this.#view || this.#searchState !== 'running') return;
			if (this.ready) this.#searchOn();
			else this.#searchState = 'stopped';
		});
	}

	/** Adds a page read from the inbox below the others; gives how many messages it added, or null if the list moved on. */
	async #addPage(page: InboxPage, view: number): Promise<number | null> {
		const known = new Set(this.pages.flatMap((p) => p.entries.map((e) => e.id)));
		const fresh = page.messages.filter((m) => !known.has(m.id) && matchesFilter(m, this.filter));
		const opened = await this.#openAll(fresh);
		if (view !== this.#view) return null;
		const last = page.messages.at(-1);
		if (last !== undefined) this.#before = this.#before === null ? last.seq : Math.min(this.#before, last.seq);
		this.more = page.more && page.messages.length > 0;
		const kept = opened.filter((m) => !this.#inbox.isGone(m.id, m.topicId, m.seq));
		if (kept.length === 0) return 0;
		const key = this.#nextKey++;
		const matches = this.#matches(kept);
		// A page read during a search, beyond what's on screen, keeps only its matches open, even one that lands after the search
		// stopped: it's shown when the search ends, and opened again then if it comes near.
		const keepOpen = this.query === '' || this.pages.length === 0;
		this.#holdOpen(keepOpen ? kept : matches);
		this.#found(matches);
		if (this.query !== '') this.#searchedPages = new Set([...this.#searchedPages, key]);
		this.pages = [...this.pages, { key, entries: kept.map(entry), open: keepOpen }];
		return kept.length;
	}

	/** New messages (oldest first): opened and put on top, or, after a long time away, the list read again from the top. */
	async #added(messages: readonly NumberedMessage[], view: number): Promise<void> {
		if (view !== this.#view) return;
		const known = new Set(this.pages.flatMap((p) => p.entries.map((e) => e.id)));
		const newest = this.pages[0]?.entries[0]?.seq ?? this.#before ?? 0;
		const fresh = messages.filter((m) => !known.has(m.id) && matchesFilter(m, this.filter) && m.seq > newest);
		if (fresh.length === 0) return;
		if (fresh.length > PAGE_SIZE) {
			// More than a page arrived (a reconnect after a long while): open only the newest page, as on unlocking.
			this.#reload();
			return;
		}
		const opened = (await this.#openAll(fresh)).filter((m) => !this.#inbox.isGone(m.id, m.topicId, m.seq)).reverse();
		if (view !== this.#view || opened.length === 0) return;
		this.#holdOpen(opened);
		this.#found(this.#matches(opened));
		const head = this.pages[0];
		if (head !== undefined && head.open && head.entries.length < PAGE_SIZE) {
			this.pages = [{ ...head, entries: [...opened.map(entry), ...head.entries] }, ...this.pages.slice(1)];
		} else {
			// The top page is full or released: the new ones start a page of their own, which can be released on its own.
			const key = this.#nextKey++;
			if (this.query !== '') this.#searchedPages = new Set([...this.#searchedPages, key]);
			this.pages = [{ key, entries: opened.map(entry), open: true }, ...this.pages];
		}
		if (this.#before === null) this.#before = opened.at(-1)?.seq ?? null;
	}

	/**
	 * Keeps the message [id] in the list as it is while its delete is confirmed: a removal of it (the relay's, as the delete lands)
	 * waits until [letGo], so it leaves only once the confirm has closed. One at a time.
	 */
	keep(id: string): void {
		this.#kept = id;
	}

	/** Lets the kept message go: a removal that came for it meanwhile takes it out now. */
	letGo(): void {
		this.#kept = null;
		const held = this.#held;
		this.#held = [];
		for (const removal of held) this.#removed(removal.ids, removal.topics);
	}

	#removed(ids: ReadonlySet<string>, topics: ReadonlyMap<string, number>): void {
		const kept = this.#kept;
		const removes = (e: FeedEntry) => {
			const left = topics.get(e.topicId);
			return ids.has(e.id) || (left !== undefined && e.seq < left);
		};
		const gone = (e: FeedEntry) => e.id !== kept && removes(e);
		if (this.pages.some((p) => p.entries.some((e) => e.id === kept && removes(e)))) this.#held.push({ ids, topics });
		if (!this.pages.some((p) => p.entries.some(gone))) return;
		this.pages = this.pages
			.map((p) => ({ ...p, entries: p.entries.filter((e) => !gone(e)) }))
			.filter((p) => p.entries.length > 0);
		this.opened = new Map([...this.opened].filter(([, m]) => !gone(m)));
		if ([...this.matched].some((id) => (ids.has(id) && id !== kept) || !this.opened.has(id)))
			this.matched = new Set([...this.matched].filter((id) => this.opened.has(id)));
	}

	/** Opens [page]'s messages again from the cache, newest first; what the cache no longer holds has gone. */
	async #reopen(page: FeedPage): Promise<InboxMessage[]> {
		const opened = await this.#openAll(await this.#inbox.read(page.entries.map((e) => e.id)));
		return opened.filter((m) => !this.#inbox.isGone(m.id, m.topicId, m.seq)).sort((a, b) => b.seq - a.seq);
	}

	/**
	 * The search's walk: released pages first (opened, searched, released again), then older pages, until the end, a stop, or as many
	 * matches as it may hold.
	 */
	#searchOn(): void {
		const run = ++this.#run;
		const view = this.#view;
		const current = () => run === this.#run && view === this.#view;
		this.#searchState = 'running';
		void (async () => {
			for (const page of this.pages) {
				if (!current()) return;
				if (this.#searchedPages.has(page.key)) continue;
				if (this.#pauses()) return;
				await this.#step(async () => {
					const now = this.pages.find((p) => p.key === page.key);
					if (!current() || now === undefined) return;
					// A released page keeps only its matches open.
					const matches = this.#matches(await this.#reopen(now));
					if (!current()) return;
					this.#holdOpen(matches);
					this.#found(matches);
					this.#searchedPages = new Set([...this.#searchedPages, page.key]);
				});
			}
			while (current() && this.more) {
				// Not followed yet: the reset that says it is starts the list, and this search with it.
				if (!this.#inbox.ready) return;
				if (this.#pauses()) return;
				await this.loadOlder();
				if (!current()) return;
				if (this.older === 'failed') {
					this.#searchState = 'stopped';
					return;
				}
			}
			if (current()) this.#searchState = 'done';
		})();
	}

	/** Pauses the search if it has found as many as it may hold. */
	#pauses(): boolean {
		if (this.matched.size < this.#pauseAt) return false;
		this.#searchState = 'paused';
		return true;
	}

	/** Opens [messages] in order; one whose topic isn't in the vault, or that its key can't open, is left out. */
	async #openAll(messages: readonly NumberedMessage[]): Promise<InboxMessage[]> {
		const opened = await Promise.all(messages.map((m) => this.#openOne(m)));
		return opened.filter((m) => m !== null);
	}

	async #openOne(message: NumberedMessage): Promise<InboxMessage | null> {
		const key = this.#keys.get(message.topic_id);
		if (key === undefined) return null;
		try {
			const payload = await this.#open(key, message.topic_id, message.ciphertext);
			return {
				id: message.id,
				topicId: message.topic_id,
				seq: message.seq,
				createdAtMs: message.created_at_ms,
				expiresAtMs: message.expires_at_ms ?? null,
				priority: message.priority,
				payload
			};
		} catch {
			// Anyone with the publish key can send to a topic: what this key can't open (garbage, a newer format) isn't shown.
			return null;
		}
	}

	#step(run: () => Promise<void>): Promise<void> {
		const next = this.#queue.then(run);
		this.#queue = next.catch(() => undefined);
		return next;
	}
}

function oldest(entries: readonly FeedEntry[]): number | null {
	return entries.reduce<number | null>((ms, e) => (ms === null ? e.createdAtMs : Math.min(ms, e.createdAtMs)), null);
}

function entry(m: InboxMessage): FeedEntry {
	return { id: m.id, topicId: m.topicId, seq: m.seq, createdAtMs: m.createdAtMs };
}
