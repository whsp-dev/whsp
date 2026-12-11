<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import Bell from '@lucide/svelte/icons/bell';
	import BellOff from '@lucide/svelte/icons/bell-off';
	import CloudOff from '@lucide/svelte/icons/cloud-off';
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import Eye from '@lucide/svelte/icons/eye';
	import RefreshCw from '@lucide/svelte/icons/refresh-cw';
	import Search from '@lucide/svelte/icons/search';
	import Square from '@lucide/svelte/icons/square';
	import Trash from '@lucide/svelte/icons/trash-2';
	import { onDestroy, tick, untrack } from 'svelte';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { page, updated } from '$app/state';
	import Busy from '$lib/components/app/Busy.svelte';
	import CliPanel from '$lib/components/app/CliPanel.svelte';
	import ConfirmDialog from '$lib/components/app/ConfirmDialog.svelte';
	import EmptyState from '$lib/components/app/EmptyState.svelte';
	import FieldHint from '$lib/components/app/FieldHint.svelte';
	import FilterSelect from '$lib/components/app/FilterSelect.svelte';
	import LiveStatus from '$lib/components/app/LiveStatus.svelte';
	import LoadOlder from '$lib/components/app/LoadOlder.svelte';
	import MessageCard from '$lib/components/app/MessageCard.svelte';
	import Notice from '$lib/components/app/Notice.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import WhatsNewDialog from '$lib/components/app/WhatsNewDialog.svelte';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { ApiError } from '$lib/api/client';
	import { priorityLabel as priorityName, shellWord } from '$lib/app/compose';
	import { Feed, type FeedEntry, type InboxMessage } from '$lib/app/feed.svelte';
	import { inbox, session, webPush } from '$lib/app/instance';
	import { LIVE_GRACE_MS } from '$lib/app/live';
	import { signInHref } from '$lib/app/returnTo';
	import { PushUnavailableError } from '$lib/app/webPush.svelte';
	import { errorMessage } from '$lib/app/messages';
	import { PageWindow } from '$lib/app/pageWindow';
	import { dateLocale } from '$lib/i18n';
	import { getLocale } from '$lib/paraglide/runtime';
	import { atLeast } from '$lib/app/busy';
	import { inPlaceOf } from '$lib/app/focus';
	import { m } from '$lib/paraglide/messages';

	// The inbox: messages from every unmuted topic, or from the one topic picked, muted or not, newest first, as the relay holds
	// them. The layout keeps the connection and the ciphertext cache; this page shows them a page at a time (docs/MOBILE.md,
	// decision 10), opening the newest page first and older ones as the reader scrolls, and lets pages far off screen go. A message
	// leaves the list when the relay says it's gone, here or in any other tab.

	/** How tall a released page's placeholder is before it has been measured: about one card per message. */
	const ESTIMATED_CARD_PX = 120;
	/** How long typing rests before the search starts. */
	const SEARCH_DELAY_MS = 250;

	const feed = new Feed(inbox);

	// A shortcut to notifications in this browser, which otherwise live on the Account page: an offer at the top while they're off
	// (until turned on or put off with "Not now", which this browser remembers), and a quiet link beside the live status that
	// always says where they stand. Nothing shows before the browser has said, so the offer never flashes past. Turned on here, the
	// offer then asks the second question the Account page asks: whether notifications show what messages say (off by default).
	const PUSH_PROMPT_KEY = 'whsp.pushPrompt';
	let pushKnown = $state(false);
	let pushBusy = $state(false);
	let pushError = $state<string | null>(null);
	let pushPutOff = $state(readPutOff());
	let askContent = $state(false);

	function readPutOff(): boolean {
		try {
			return localStorage.getItem(PUSH_PROMPT_KEY) === 'later';
		} catch {
			// Storage can be off (a private window, a strict setting): the offer then shows each visit.
			return false;
		}
	}

	function putOffPush() {
		pushPutOff = true;
		try {
			localStorage.setItem(PUSH_PROMPT_KEY, 'later');
		} catch {
			// See readPutOff: without storage it's put off for this visit only.
		}
	}

	async function turnOnPush() {
		pushError = null;
		pushBusy = true;
		try {
			await atLeast(webPush.enable());
			askContent = !webPush.content;
		} catch (caught) {
			// No room on the account: the account page lists the devices, with one to replace.
			if (caught instanceof ApiError && caught.code === 'device_limit') {
				const section = '#notifications';
				await goto(resolve(`/app/account${section}`));
				return;
			}
			pushError =
				caught instanceof PushUnavailableError ? m.account_push_failed() : errorMessage(caught, 'notifications');
		} finally {
			pushBusy = false;
		}
	}

	async function showContent() {
		pushError = null;
		pushBusy = true;
		try {
			await atLeast(webPush.setContent(true));
			askContent = false;
		} catch (caught) {
			pushError =
				caught instanceof PushUnavailableError ? m.account_push_failed() : errorMessage(caught, 'notifications');
		} finally {
			pushBusy = false;
		}
	}

	$effect(() => {
		void webPush
			.refresh()
			.catch(() => undefined)
			.finally(() => (pushKnown = true));
	});

	const offerPush = $derived(pushKnown && webPush.status === 'off' && !pushPutOff);
	const offerContent = $derived(askContent && webPush.status === 'on' && !webPush.content);

	let filter = $state('all');
	let priority = $state('1');
	let searchText = $state('');
	/** The message whose delete is being confirmed, while its confirm is open. */
	let confirming = $state<InboxMessage | null>(null);
	let deleting = $state(false);
	let deleteError = $state<string | null>(null);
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
	// A filter on a topic since removed shows everything again. A muted topic stays pickable: muting leaves it out of All only.
	const chosen = $derived(filter !== 'all' && names.has(filter) ? filter : 'all');
	const chosenMuted = $derived(chosen !== 'all' && !followed.has(chosen));
	let unmuting = $state(false);
	/** Why unmuting a topic from the note failed, shown while that topic is picked. */
	let unmuteError = $state<{ topic: string; message: string } | null>(null);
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
	// The connection is said to be down only once it has been for LIVE_GRACE_MS: a quick (re)connect shows nothing.
	const down = $derived(inbox.status === 'connecting' || inbox.status === 'reconnecting');
	let waited = $state(false);
	$effect(() => {
		if (!down) {
			waited = false;
			return;
		}
		const timer = setTimeout(() => (waited = true), LIVE_GRACE_MS);
		return () => {
			clearTimeout(timer);
		};
	});
	// The vault's topics the server no longer carries, in the vault's order, named as the locale lists names.
	const gone = $derived(topics.filter((t) => session.goneTopics.has(t.topic_id)).map((t) => t.name));
	const goneList = $derived(new Intl.ListFormat(getLocale(), { type: 'conjunction' }).format(gone));
	const priorityLabel = $derived(priorityName(minPriority));
	const filterOptions = $derived([
		{ value: 'all', label: m.inbox_filter_all() },
		...unmuted.map((t) => ({ value: t.topic_id, label: t.name })),
		...topics
			.filter((t) => t.muted)
			.map((t) => ({ value: t.topic_id, label: t.name, group: m.inbox_filter_muted_group() }))
	]);
	const priorityOptions = [
		{ value: '1', label: m.inbox_priority_any() },
		...[2, 3, 4].map((value) => ({
			value: String(value),
			label: m.inbox_priority_and_up({ priority: priorityName(value) })
		})),
		{ value: '5', label: m.inbox_priority_only({ priority: priorityName(5) }) }
	];
	const olderError = $derived(
		feed.olderError === null ? null : m.inbox_older_error({ reason: errorMessage(feed.olderError, 'load') })
	);
	/** How far the search has looked; nothing once it stopped before looking at anything: the empty list says so. */
	const searchMessage = $derived.by(() => {
		const { state, searched, oldestMs } = feed.search;
		// The sentence ends with it, and its full stop is enough after an abbreviated month ("3. Dez.").
		const date = day(oldestMs).replace(/\.$/, '');
		if (state === 'running')
			return oldestMs === null
				? m.inbox_search_running({ searched })
				: m.inbox_search_running_back_to({ searched, date });
		if (state === 'done') return m.inbox_search_done({ count: shown.length, searched });
		return oldestMs === null ? null : m.inbox_search_partial({ count: shown.length, searched, date });
	});
	/** The empty list's heading: what it shows, by topic and priority. */
	const emptyTitle = $derived.by(() => {
		const topic = chosen === 'all' ? null : (names.get(chosen) ?? '');
		const priority = minPriority > 1 ? priorityLabel : null;
		if (topic !== null && priority !== null) return m.inbox_empty_title_topic_priority({ topic, priority });
		if (topic !== null) return m.inbox_empty_title_topic({ topic });
		if (priority !== null) return m.inbox_empty_title_priority({ priority });
		return m.inbox_empty_title();
	});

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
		if (session.status !== 'unlocked') void goto(signInHref(page.url), { replaceState: true });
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
			const next = inPlaceOf(shown, target.index);
			((next === undefined ? null : cards[next.id]) ?? listHeading)?.focus();
		});
	});

	// A message that leaves the list while its confirm is open (deleted elsewhere, expired) closes it: there's nothing to delete.
	$effect(() => {
		const message = confirming;
		if (message !== null && !deleting && !shown.some((m) => m.id === message.id)) confirming = null;
	});

	function askDelete(message: InboxMessage) {
		deleteError = null;
		confirming = message;
	}

	// The card stays as it is while the delete runs (the feed keeps it from the relay's removal), and goes once the confirm has
	// closed. One the relay no longer has is deleted too.
	async function remove() {
		const message = confirming;
		if (message === null || deleting) return;
		const { id, topicId } = message;
		deleting = true;
		deleteError = null;
		feed.keep(id);
		try {
			await atLeast(session.deleteMessage(topicId, id));
		} catch (caught) {
			if (caught instanceof ApiError && caught.code === 'not_found') {
				inbox.gone(topicId, id);
			} else {
				deleteError = errorMessage(caught, 'delete');
				feed.letGo();
				return;
			}
		} finally {
			deleting = false;
		}
		refocus = { id, index: shown.findIndex((m) => m.id === id) };
		confirming = null;
	}

	// Unmuting from the note keeps the topic picked: the note goes and the topic moves up among the others.
	async function unmute() {
		const topic = chosen;
		unmuteError = null;
		unmuting = true;
		try {
			await atLeast(session.setTopicMuted(topic, false));
		} catch (caught) {
			unmuteError = { topic, message: errorMessage(caught, 'vault') };
		} finally {
			unmuting = false;
		}
	}

	function day(ms: number | null): string {
		return ms === null ? '' : new Date(ms).toLocaleDateString(dateLocale(), { day: 'numeric', month: 'short' });
	}
</script>

<svelte:head><title>{m.page_title({ page: m.inbox_title() })}</title></svelte:head>

{#snippet card(message: InboxMessage)}
	<MessageCard
		{message}
		topicName={names.get(message.topicId) ?? m.inbox_unknown_topic()}
		ondelete={() => askDelete(message)}
		bind:ref={cards[message.id]}
	/>
{/snippet}

{#if session.status === 'unlocked'}
	<WhatsNewDialog />
	<ConfirmDialog
		bind:open={
			() => confirming !== null,
			(open) => {
				if (!open) confirming = null;
			}
		}
		title={m.message_delete_title()}
		description={m.message_delete_description()}
		keep={m.message_delete_keep()}
		confirm={m.message_delete_confirm()}
		icon={Trash}
		busy={deleting}
		error={deleteError}
		onconfirm={remove}
		ondone={() => feed.letGo()}
	/>
	<div class="grid grid-cols-[minmax(0,1fr)] gap-8">
		<PageHeading title={m.inbox_title()}>
			{m.inbox_intro()}
		</PageHeading>

		{#if updated.current}
			<!-- A deploy since this tab loaded (svelte.config.js, version): offered, never done by itself. -->
			<Notice tone="accent" icon={RefreshCw} data-testid="web-updated">
				{m.inbox_web_updated()}
				{#snippet action()}
					<Button variant="outline" size="sm" onclick={() => location.reload()}>{m.inbox_web_updated_reload()}</Button>
				{/snippet}
			</Notice>
		{/if}

		{#if inbox.status === 'reconnecting' && waited}
			<Notice tone="warning" dashed>
				{m.inbox_reconnecting()}
				{#snippet action()}
					<Button variant="outline" size="sm" onclick={() => inbox.retryNow()}>
						<RefreshCw strokeWidth={1.5} aria-hidden="true" />
						{m.inbox_retry_now()}
					</Button>
				{/snippet}
			</Notice>
		{:else if inbox.status === 'failed'}
			<Notice tone="danger" role="alert">
				{m.inbox_connection_refused({ reason: inbox.failure ?? 'refused' })}
			</Notice>
		{/if}

		{#if offerPush}
			<Notice tone="accent" icon={Bell} data-testid="push-offer" aria-busy={pushBusy}>
				{m.inbox_push_prompt()}
				{#snippet action()}
					<div class="flex flex-wrap items-center gap-2">
						<Button size="sm" disabled={pushBusy} onclick={turnOnPush}>
							{#if pushBusy}<LoaderCircle
									class="motion-safe:animate-spin"
									strokeWidth={1.5}
									aria-hidden="true"
								/>{:else}<Bell strokeWidth={1.5} aria-hidden="true" />{/if}
							{m.account_push_enable()}
						</Button>
						<Button variant="ghost" size="sm" disabled={pushBusy} onclick={putOffPush}>{m.inbox_push_not_now()}</Button>
					</div>
				{/snippet}
			</Notice>
		{/if}
		{#if offerContent}
			<Notice tone="accent" icon={Eye} data-testid="push-content-offer" aria-busy={pushBusy}>
				{m.inbox_push_content_prompt()}
				{#snippet action()}
					<div class="flex flex-wrap items-center gap-2">
						<Button size="sm" disabled={pushBusy} onclick={showContent}>
							{#if pushBusy}<LoaderCircle
									class="motion-safe:animate-spin"
									strokeWidth={1.5}
									aria-hidden="true"
								/>{:else}<Eye strokeWidth={1.5} aria-hidden="true" />{/if}
							{m.account_push_content_enable()}
						</Button>
						<Button variant="ghost" size="sm" disabled={pushBusy} onclick={() => (askContent = false)}>
							{m.inbox_push_content_keep_private()}
						</Button>
					</div>
				{/snippet}
			</Notice>
		{/if}
		{#if pushError !== null}
			<Notice tone="danger" role="alert">{pushError}</Notice>
		{/if}

		{#if gone.length > 0}
			<Notice tone="warning" icon={CloudOff} data-testid="topics-gone">
				{gone.length === 1 ? m.inbox_topic_gone({ topic: goneList }) : m.inbox_topics_gone({ topics: goneList })}
				{#snippet action()}
					<Button variant="outline" size="sm" href={resolve('/app/topics')}>{m.inbox_topics_gone_open()}</Button>
				{/snippet}
			</Notice>
		{/if}

		{#if topics.length === 0}
			<EmptyState title={m.inbox_no_topics_title()} data-testid="inbox-empty">
				<ParaglideMessage message={m.inbox_no_topics_body} inputs={{}}>
					{#snippet link({ children }: Markup)}<a class="link-quiet" href="{resolve('/app/topics')}#new-topic">
							{@render children?.()}
						</a>{/snippet}
				</ParaglideMessage>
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
							{m.inbox_list_heading()}
							<span class="text-phosphor" data-testid="message-count">
								{count}{(searching ? feed.search.state !== 'done' : feed.more) ? '+' : ''}
							</span>
						</h2>
						<LiveStatus status={inbox.status} {waited} />
						{#if pushKnown && webPush.status !== 'unsupported'}
							<a
								class="flex items-center gap-1.5 text-xs link-quiet text-fg-muted"
								href="{resolve('/app/account')}#notifications"
								data-testid="push-link"
							>
								{#if webPush.status === 'on'}
									<Bell class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
									{webPush.content ? m.inbox_push_link_on_content() : m.inbox_push_link_on()}
								{:else}
									<BellOff class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
									{webPush.status === 'blocked' ? m.inbox_push_link_blocked() : m.inbox_push_link_off()}
								{/if}
							</a>
						{/if}
					</div>
					<div class="flex flex-wrap items-center gap-x-4 gap-y-2">
						<FilterSelect
							id="topic-filter"
							label={m.inbox_topic_filter_label()}
							bind:value={filter}
							options={filterOptions}
							icon={chosenMuted ? BellOff : undefined}
						/>
						<FilterSelect
							id="priority-filter"
							label={m.inbox_priority_filter_label()}
							bind:value={priority}
							options={priorityOptions}
						/>
					</div>
				</div>

				<div class="grid gap-1.5">
					<Label for="message-search">{m.inbox_search_label()}</Label>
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
					<FieldHint id="message-search-hint">
						<ParaglideMessage message={m.inbox_search_hint} inputs={{ example: '#tag' }}>
							{#snippet code({ children }: Markup)}<code class="font-mono">{@render children?.()}</code>{/snippet}
						</ParaglideMessage>
					</FieldHint>
				</div>

				{#if chosenMuted}
					<Notice tone="muted" data-testid="muted-note" aria-busy={unmuting}>
						{m.inbox_muted_note()}
						{#snippet action()}
							<Button variant="outline" size="sm" disabled={unmuting} onclick={unmute}>
								{#if unmuting}
									<LoaderCircle class="motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />
								{:else}
									<Bell strokeWidth={1.5} aria-hidden="true" />
								{/if}
								{m.inbox_unmute()}
							</Button>
						{/snippet}
					</Notice>
					{#if unmuteError?.topic === chosen}
						<Notice tone="danger" role="alert">{unmuteError.message}</Notice>
					{/if}
				{/if}

				{#if !feed.ready && feed.older !== 'failed'}
					<Busy message={m.inbox_opening_messages()} />
				{:else if unmuted.length === 0 && chosen === 'all'}
					<EmptyState title={m.inbox_all_muted_title()} data-testid="inbox-empty">
						<ParaglideMessage message={m.inbox_all_muted_body} inputs={{}}>
							{#snippet link({ children }: Markup)}<a class="link-quiet" href={resolve('/app/topics')}>
									{@render children?.()}
								</a>{/snippet}
						</ParaglideMessage>
					</EmptyState>
				{:else if searching && shown.length === 0 && feed.search.state !== 'running'}
					<EmptyState title={m.inbox_search_empty_title({ query: feed.query })} data-testid="inbox-empty">
						{feed.search.state === 'done' ? m.inbox_search_empty_done() : m.inbox_search_empty_partial()}
					</EmptyState>
				{:else if !searching && count === 0 && !feed.more && feed.ready}
					<EmptyState
						title={emptyTitle}
						command={`whsp pub ${shellWord(
							names.get(chosen === 'all' ? (unmuted[0]?.topic_id ?? '') : chosen) ?? 'alerts'
						)} "backup finished"`}
						data-testid="inbox-empty"
					>
						<ParaglideMessage message={m.inbox_empty_body} inputs={{}}>
							{#snippet link({ children }: Markup)}<a class="link-quiet" href={resolve('/app/topics')}>
									{@render children?.()}
								</a>{/snippet}
						</ParaglideMessage>
					</EmptyState>
				{:else if searching}
					<ol class="grid gap-3" aria-label={m.inbox_search_results_label()}>
						{#each shown as message (message.id)}
							<li>{@render card(message)}</li>
						{/each}
					</ol>
				{:else}
					<ol class="grid gap-3" aria-label={m.inbox_list_label()}>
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
						<div>
							<Busy message={searchMessage} spinner={feed.search.state === 'running'} />
							<!-- Always here, so a screen reader hears it fill: the pause is the search's own doing. -->
							<p role="status" class="text-xs text-fg-muted">
								{#if feed.search.state === 'paused'}{m.inbox_search_paused()}{/if}
							</p>
						</div>
						{#if feed.search.state !== 'done'}
							<!-- One button that changes what it does, so focus stays on it. -->
							<Button
								variant="outline"
								size="sm"
								onclick={() => (feed.search.state === 'running' ? feed.stopSearch() : feed.resumeSearch())}
							>
								{#if feed.search.state === 'running'}
									<Square strokeWidth={1.5} aria-hidden="true" />
									{m.inbox_search_stop()}
								{:else}
									<Search strokeWidth={1.5} aria-hidden="true" />
									{m.inbox_search_older()}
								{/if}
							</Button>
						{/if}
					</div>
				{:else if (feed.ready || feed.older === 'failed') && !(count === 0 && !feed.more)}
					<LoadOlder
						more={feed.more}
						loading={feed.older === 'loading'}
						error={olderError}
						announcement={feed.announcement}
						label={feed.ready ? m.inbox_load_older() : m.inbox_load_messages()}
						end={m.inbox_history_end()}
						onload={() => void feed.loadOlder()}
					/>
				{/if}

				<!-- The other way to read the same messages: under the list, as an alternative to it, not a step before it. The "or"
				     sits the same distance from the list as from the panel. -->
				{#if feed.ready && unmuted.length > 0}
					<div class="grid gap-4" data-testid="cli-read">
						<div class="flex items-center gap-3 text-xs text-fg-muted" aria-hidden="true">
							<span class="h-px flex-1 bg-hairline"></span>{m.inbox_cli_or()}<span class="h-px flex-1 bg-hairline"
							></span>
						</div>
						<CliPanel
							topics={unmuted}
							{counts}
							partial={feed.more}
							chosen={chosenMuted ? 'all' : chosen}
							muted={topics.length - unmuted.length}
							folded={count > 0}
						/>
					</div>
				{/if}
			</section>
		{/if}
	</div>
{:else}
	<h1 class="sr-only">{m.inbox_title()}</h1>
	<Busy message={m.inbox_opening_signin()} />
{/if}
