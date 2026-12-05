<script lang="ts">
	import RefreshCw from '@lucide/svelte/icons/refresh-cw';
	import Search from '@lucide/svelte/icons/search';
	import Square from '@lucide/svelte/icons/square';
	import { onDestroy, tick, untrack } from 'svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import Busy from '$lib/components/app/Busy.svelte';
	import CliPanel from '$lib/components/app/CliPanel.svelte';
	import EmptyState from '$lib/components/app/EmptyState.svelte';
	import FilterSelect from '$lib/components/app/FilterSelect.svelte';
	import LiveStatus from '$lib/components/app/LiveStatus.svelte';
	import LoadOlder from '$lib/components/app/LoadOlder.svelte';
	import MessageCard from '$lib/components/app/MessageCard.svelte';
	import Notice from '$lib/components/app/Notice.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { ApiError } from '$lib/api/client';
	import { PRIORITIES, shellWord } from '$lib/app/compose';
	import { Feed, type FeedEntry, type InboxMessage } from '$lib/app/feed.svelte';
	import { inbox, session } from '$lib/app/instance';
	import { errorMessage } from '$lib/app/messages';
	import { PageWindow } from '$lib/app/pageWindow';

	// The inbox: messages from every unmuted topic, newest first, as the relay holds them. The layout keeps the connection and the
	// ciphertext cache; this page shows them a page at a time (docs/MOBILE.md, decision 10), opening the newest page first and older
	// ones as the reader scrolls, and lets pages far off screen go. A message leaves the list when the relay says it's gone, here or
	// in any other tab.

	/** How tall a released page's placeholder is before it has been measured: about one card per message. */
	const ESTIMATED_CARD_PX = 120;
	/** How long typing rests before the search starts. */
	const SEARCH_DELAY_MS = 250;

	const feed = new Feed(inbox);

	let filter = $state('all');
	let priority = $state('1');
	let searchText = $state('');
	let deleting = $state<ReadonlySet<string>>(new Set());
	let deleteErrors = $state<ReadonlyMap<string, string>>(new Map());
	let cards = $state<Record<string, HTMLElement | null | undefined>>({});
	let listHeading = $state<HTMLHeadingElement | null>(null);
	/** The measured height of each released page, so its placeholder holds its place. */
	let heights = $state.raw<ReadonlyMap<number, number>>(new Map());
	/** Where focus goes when the message being deleted leaves the list: its place in it. */
	let refocus = $state<{ id: string; index: number } | null>(null);

	const topics = $derived(session.vault?.topics ?? []);
	const names = $derived(new Map(topics.map((t) => [t.topic_id, t.name])));
	const unmuted = $derived(topics.filter((t) => !t.muted));
	const followed = $derived(new Set(unmuted.map((t) => t.topic_id)));
	// A filter on a topic since muted or removed shows everything again.
	const chosen = $derived(filter !== 'all' && followed.has(filter) ? filter : 'all');
	const minPriority = $derived(Number(priority));
	const searching = $derived(feed.query !== '');
	const shows = (e: FeedEntry) => (chosen === 'all' ? followed.has(e.topicId) : e.topicId === chosen);
	/** Every loaded message the list shows, opened or not. */
	const entries = $derived(feed.pages.flatMap((p) => p.entries.filter(shows)));
	/** What the list shows on screen, in order: the open pages' messages, or the search's matches. */
	const shown = $derived(
		searching
			? entries.flatMap((e) => (feed.matched.has(e.id) ? (feed.opened.get(e.id) ?? []) : []))
			: feed.pages.flatMap((p) => (p.open ? p.entries.filter(shows).flatMap((e) => feed.opened.get(e.id) ?? []) : []))
	);
	const count = $derived(searching ? shown.length : entries.length);
	/** How many messages of each topic are loaded, for the terminal panel's list. */
	const counts = $derived(
		feed.pages
			.flatMap((p) => p.entries)
			.reduce((byTopic, e) => byTopic.set(e.topicId, (byTopic.get(e.topicId) ?? 0) + 1), new Map<string, number>())
	);
	const refused = $derived([...inbox.refusedTopics].map((id) => names.get(id)).filter((name) => name !== undefined));
	const priorityLabel = $derived(PRIORITIES.find((p) => p.value === minPriority)?.label ?? 'default');
	const filterOptions = $derived([
		{ value: 'all', label: 'All unmuted' },
		...unmuted.map((t) => ({ value: t.topic_id, label: t.name }))
	]);
	const priorityOptions = [
		{ value: '1', label: 'Any' },
		...PRIORITIES.slice(1, 4).map((p) => ({ value: String(p.value), label: `${p.label} and up` })),
		{ value: '5', label: 'max only' }
	];
	const olderError = $derived(
		feed.olderError === null ? null : `Older messages couldn’t be loaded. ${errorMessage(feed.olderError, 'load')}`
	);

	// Pages far off screen let their plaintext go and come back when the reader scrolls near them again. Not while searching:
	// the search shows only its matches, which it keeps.
	const pageWindow = new PageWindow({
		near: (key) => void feed.restore(key),
		far: (key, items) => {
			if (searching || items.length === 0) return;
			const page = feed.pages.find((p) => p.key === key);
			if (!page?.open) return;
			if (items.some((item) => item.contains(document.activeElement))) return;
			const tops = items.map((item) => item.getBoundingClientRect());
			const height = Math.max(...tops.map((r) => r.bottom)) - Math.min(...tops.map((r) => r.top));
			heights = new Map([...heights, [key, height]]);
			feed.release(key);
		}
	});
	onDestroy(() => pageWindow.disconnect());

	$effect(() => {
		if (session.status !== 'unlocked') void goto(resolve('/app/sign-in'), { replaceState: true });
	});

	// The list follows the vault's keys: one page at a time, from when the page opens until it closes.
	$effect(() => {
		untrack(() => feed.start(session.vault?.topics ?? []));
		return () => feed.dispose();
	});
	$effect(() => {
		const keys = topics;
		untrack(() => feed.setTopics(keys));
	});

	// Topic and priority are the server's filters: a filtered list pages the same way.
	$effect(() => {
		const next = { topic: chosen === 'all' ? null : chosen, minPriority };
		untrack(() => feed.setFilter(next));
	});

	// The search starts once typing rests, and a blank one ends it.
	$effect(() => {
		const query = searchText;
		const timer = setTimeout(() => feed.setQuery(query), query.trim() === '' ? 0 : SEARCH_DELAY_MS);
		return () => clearTimeout(timer);
	});

	// Looking at the inbox is reading it: the badge on its link clears, and stays clear while it's open.
	$effect(() => {
		if (inbox.unseen.size > 0) inbox.markSeen();
	});

	// The deleted message's card is gone: focus the one that took its place, else the one before, else the list's heading.
	$effect(() => {
		const target = refocus;
		if (target === null || shown.some((m) => m.id === target.id)) return;
		refocus = null;
		void tick().then(() => {
			const next = shown[Math.min(target.index, shown.length - 1)];
			((next === undefined ? null : cards[next.id]) ?? listHeading)?.focus();
		});
	});

	async function remove(message: InboxMessage) {
		const { id, topicId } = message;
		deleting = new Set([...deleting, id]);
		deleteErrors = new Map([...deleteErrors].filter(([key]) => key !== id));
		refocus = { id, index: shown.findIndex((m) => m.id === id) };
		try {
			await session.deleteMessage(topicId, id);
		} catch (caught) {
			if (caught instanceof ApiError && caught.code === 'not_found') {
				inbox.gone(topicId, id);
			} else {
				refocus = null;
				deleteErrors = new Map([...deleteErrors, [id, errorMessage(caught, 'delete')]]);
			}
		} finally {
			deleting = new Set([...deleting].filter((key) => key !== id));
		}
	}

	function day(ms: number | null): string {
		return ms === null ? '' : new Date(ms).toLocaleDateString(undefined, { day: 'numeric', month: 'short' });
	}
</script>

<svelte:head><title>Inbox · whsp</title></svelte:head>

{#snippet card(message: InboxMessage)}
	<MessageCard
		{message}
		topicName={names.get(message.topicId) ?? 'unknown topic'}
		deleting={deleting.has(message.id)}
		error={deleteErrors.get(message.id) ?? null}
		ondelete={() => remove(message)}
		bind:ref={cards[message.id]}
	/>
{/snippet}

{#if session.status === 'unlocked'}
	<div class="grid grid-cols-[minmax(0,1fr)] gap-8">
		<PageHeading title="Inbox">
			Messages from your unmuted topics, opened here with the keys in your vault. Each stays as long as its sender
			chose, then leaves every screen, as does one you delete.
		</PageHeading>

		{#if inbox.status === 'reconnecting'}
			<Notice tone="warning" dashed>
				The connection dropped. Reconnecting; what’s below may be out of date until then.
				{#snippet action()}
					<Button variant="outline" size="sm" onclick={() => inbox.retryNow()}>
						<RefreshCw strokeWidth={1.5} aria-hidden="true" />
						Retry now
					</Button>
				{/snippet}
			</Notice>
		{:else if inbox.status === 'failed'}
			<Notice tone="danger" role="alert">
				The server refused the live connection ({inbox.failure}). Reload the page to try again.
			</Notice>
		{/if}

		{#if refused.length > 0}
			<Notice tone="warning">
				The server no longer carries {refused.join(', ')}: it was removed on another device. Remove it from
				<a class="link-quiet" href={resolve('/app/topics')}>your topics</a> too.
			</Notice>
		{/if}

		{#if topics.length === 0}
			<EmptyState title="No topics yet." data-testid="inbox-empty">
				Messages arrive on topics. <a class="link-quiet" href="{resolve('/app/topics')}#new-topic">Add a topic</a> and give
				its publish key to whatever sends alerts; what it sends shows up here as it arrives.
			</EmptyState>
		{:else}
			<section class="grid grid-cols-[minmax(0,1fr)] gap-4" aria-labelledby="messages-heading">
				<div class="flex flex-wrap items-center justify-between gap-3">
					<div class="flex flex-wrap items-center gap-x-5 gap-y-1">
						<h2
							id="messages-heading"
							bind:this={listHeading}
							tabindex="-1"
							class="text-xs tracking-widest text-fg-muted uppercase outline-none"
						>
							Messages <span class="text-phosphor" data-testid="message-count">
								{count}{feed.more && !searching ? '+' : ''}
							</span>
						</h2>
						<LiveStatus status={inbox.status} />
					</div>
					<div class="flex flex-wrap items-center gap-x-4 gap-y-2">
						<FilterSelect id="topic-filter" label="Filter by topic" bind:value={filter} options={filterOptions} />
						<FilterSelect id="priority-filter" label="Priority" bind:value={priority} options={priorityOptions} />
					</div>
				</div>

				<div class="grid gap-1.5">
					<Label for="message-search" class="text-xs text-fg-muted">Search messages</Label>
					<div class="relative">
						<Search
							class="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-fg-muted"
							strokeWidth={1.5}
							aria-hidden="true"
						/>
						<Input
							id="message-search"
							type="search"
							class="pl-9"
							autocomplete="off"
							spellcheck={false}
							aria-describedby="message-search-hint"
							bind:value={searchText}
						/>
					</div>
					<p id="message-search-hint" class="font-sans text-xs text-fg-muted">
						Words, or <code class="font-mono">#tag</code>. Searched here in your browser: the server can’t read them.
					</p>
				</div>

				{#if !feed.ready && feed.older !== 'failed'}
					<Busy message="Opening your messages…" />
				{:else if unmuted.length === 0}
					<EmptyState title="Every topic is muted." data-testid="inbox-empty">
						Unmute one in <a class="link-quiet" href={resolve('/app/topics')}>your topics</a> to see its messages here.
					</EmptyState>
				{:else if searching && shown.length === 0 && feed.search.state !== 'running'}
					<EmptyState title="No messages match “{feed.query}”." data-testid="inbox-empty">
						{feed.search.state === 'done'
							? 'Nothing the server holds for these topics has it.'
							: 'Nothing loaded so far has it; search older messages to look further.'}
					</EmptyState>
				{:else if !searching && count === 0 && !feed.more && feed.ready}
					<EmptyState
						title="No messages{chosen === 'all' ? '' : ` in ${names.get(chosen) ?? ''}`}{minPriority > 1
							? ` at ${priorityLabel} priority or above`
							: ''}."
						command={`whsp pub ${shellWord(
							names.get(chosen === 'all' ? (unmuted[0]?.topic_id ?? '') : chosen) ?? 'alerts'
						)} "backup finished"`}
						data-testid="inbox-empty"
					>
						Send one from its card in <a class="link-quiet" href={resolve('/app/topics')}>your topics</a>, or from any
						machine with the topic’s publish key:
					</EmptyState>
				{:else if searching}
					<ol class="grid gap-3" aria-label="Messages matching your search">
						{#each shown as message (message.id)}
							<li>{@render card(message)}</li>
						{/each}
					</ol>
				{:else}
					<ol class="grid gap-3" aria-label="Messages">
						{#each feed.pages as page (page.key)}
							{#if page.open}
								{#each page.entries as entry (entry.id)}
									{@const message = shows(entry) ? feed.opened.get(entry.id) : undefined}
									{#if message !== undefined}
										<li {@attach pageWindow.watch(page.key)}>{@render card(message)}</li>
									{/if}
								{/each}
							{:else if page.entries.some(shows)}
								<!-- A page far off screen, its plaintext let go: its height holds its place until it comes near again. -->
								<li
									aria-hidden="true"
									style:height="{heights.get(page.key) ?? page.entries.filter(shows).length * ESTIMATED_CARD_PX}px"
									data-testid="released-page"
									{@attach pageWindow.watch(page.key)}
								></li>
							{/if}
						{/each}
					</ol>
				{/if}

				{#if searching}
					<div class="flex flex-wrap items-center justify-between gap-3" data-testid="search-progress">
						{#if feed.search.state === 'running'}
							<Busy
								message="Searching older messages… {feed.search.searched} searched so far{feed.search.oldestMs === null
									? ''
									: `, back to ${day(feed.search.oldestMs)}`}."
							/>
							<Button variant="outline" size="sm" onclick={() => feed.stopSearch()}>
								<Square strokeWidth={1.5} aria-hidden="true" />
								Stop searching
							</Button>
						{:else}
							<p role="status" class="text-xs text-fg-muted">
								{shown.length}
								{shown.length === 1 ? 'match' : 'matches'} in
								{feed.search.searched}
								{feed.search.searched === 1 ? 'message' : 'messages'}{feed.search.state === 'done'
									? ': every message the server holds.'
									: `, back to ${day(feed.search.oldestMs)}.`}
							</p>
							{#if feed.search.state === 'stopped'}
								<Button variant="outline" size="sm" onclick={() => feed.resumeSearch()}>
									<Search strokeWidth={1.5} aria-hidden="true" />
									Search older messages
								</Button>
							{/if}
						{/if}
					</div>
				{:else if (feed.ready || feed.older === 'failed') && !(count === 0 && !feed.more)}
					<LoadOlder
						more={feed.more}
						loading={feed.older === 'loading'}
						error={olderError}
						announcement={feed.announcement}
						label={feed.ready ? 'Load older messages' : 'Load messages'}
						end="No older messages: the server keeps each one only as long as its sender chose."
						onload={() => void feed.loadOlder()}
					/>
				{/if}

				<!-- The other way to read the same messages: under the list, as an alternative to it, not a step before it. The "or"
				     sits the same distance from the list as from the panel. -->
				{#if feed.ready && unmuted.length > 0}
					<div class="grid gap-4" data-testid="cli-read">
						<div class="flex items-center gap-3 text-xs text-fg-muted" aria-hidden="true">
							<span class="h-px flex-1 bg-hairline"></span>or<span class="h-px flex-1 bg-hairline"></span>
						</div>
						<CliPanel
							topics={unmuted}
							{counts}
							partial={feed.more}
							{chosen}
							muted={topics.length - unmuted.length}
							folded={count > 0}
						/>
					</div>
				{/if}
			</section>
		{/if}
	</div>
{:else}
	<h1 class="sr-only">Inbox</h1>
	<Busy message="Opening sign-in…" />
{/if}
