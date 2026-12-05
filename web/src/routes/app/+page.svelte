<script lang="ts">
	import CircleAlert from '@lucide/svelte/icons/circle-alert';
	import RefreshCw from '@lucide/svelte/icons/refresh-cw';
	import { tick } from 'svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import Busy from '$lib/components/app/Busy.svelte';
	import CliPanel from '$lib/components/app/CliPanel.svelte';
	import MessageCard from '$lib/components/app/MessageCard.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import { Button } from '$lib/components/ui/button';
	import { Label } from '$lib/components/ui/label';
	import { ApiError } from '$lib/api/client';
	import { inbox, session } from '$lib/app/instance';
	import { shellWord } from '$lib/app/compose';
	import { errorMessage } from '$lib/app/messages';

	// The live inbox: messages from every unmuted topic, newest first, as the relay holds them right now. The layout keeps the
	// connection; this page shows it. A message leaves the list only when the relay says it's gone, here or in any other tab.

	/** How many messages show at first, and how many more each "show older" adds. */
	const PAGE = 100;

	let filter = $state('all');
	let showing = $state(PAGE);
	let deleting = $state<ReadonlySet<string>>(new Set());
	let deleteErrors = $state<ReadonlyMap<string, string>>(new Map());
	let cards = $state<(HTMLElement | null | undefined)[]>([]);
	let listHeading = $state<HTMLHeadingElement | null>(null);
	/** Where focus goes when the message being deleted leaves the list: its place in it. */
	let refocus = $state<{ id: string; index: number } | null>(null);

	const topics = $derived(session.vault?.topics ?? []);
	const names = $derived(new Map(topics.map((t) => [t.topic_id, t.name])));
	const unmuted = $derived(topics.filter((t) => !t.muted));
	const followed = $derived(new Set(unmuted.map((t) => t.topic_id)));
	// A filter on a topic since muted or removed shows everything again.
	const chosen = $derived(filter !== 'all' && followed.has(filter) ? filter : 'all');
	const visible = $derived(
		inbox.messages.filter((m) => (chosen === 'all' ? followed.has(m.topicId) : m.topicId === chosen))
	);
	const shown = $derived(visible.slice(0, showing));
	/** How many messages each topic holds now, for the terminal panel's list. */
	const counts = $derived(
		inbox.messages.reduce(
			(byTopic, m) => byTopic.set(m.topicId, (byTopic.get(m.topicId) ?? 0) + 1),
			new Map<string, number>()
		)
	);
	const loading = $derived(
		!inbox.loaded && (inbox.status === 'connecting' || [...inbox.loadingTopics].some((id) => followed.has(id)))
	);
	const refused = $derived(
		[...inbox.refusedTopics.keys()].map((id) => names.get(id)).filter((name) => name !== undefined)
	);

	$effect(() => {
		if (session.status !== 'unlocked') void goto(resolve('/app/sign-in'), { replaceState: true });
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
			const next = cards[Math.min(target.index, shown.length - 1)];
			(next ?? listHeading)?.focus();
		});
	});

	async function remove(topicId: string, id: string, index: number) {
		deleting = new Set([...deleting, id]);
		deleteErrors = new Map([...deleteErrors].filter(([key]) => key !== id));
		refocus = { id, index };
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
</script>

<svelte:head><title>Inbox · whsp</title></svelte:head>

{#if session.status === 'unlocked'}
	<div class="grid grid-cols-[minmax(0,1fr)] gap-8">
		<PageHeading title="Inbox">
			Messages from your unmuted topics, opened here with the keys in your vault. Each stays as long as its sender
			chose, then leaves every screen, as does one you delete.
		</PageHeading>

		{#if inbox.status === 'reconnecting'}
			<div
				class="flex flex-wrap items-center justify-between gap-3 border border-dashed border-warning/60 px-3 py-2 font-sans text-sm text-fg-muted"
			>
				<span>The connection dropped. Reconnecting; what’s below may be out of date until then.</span>
				<Button variant="outline" size="sm" onclick={() => inbox.retryNow()}>
					<RefreshCw strokeWidth={1.5} aria-hidden="true" />
					Retry now
				</Button>
			</div>
		{:else if inbox.status === 'failed'}
			<p role="alert" class="flex items-start gap-2 border border-danger/60 bg-danger/10 px-3 py-2 font-sans text-sm">
				<CircleAlert class="mt-0.5 size-4 shrink-0 text-danger" strokeWidth={1.5} aria-hidden="true" />
				<span>The server refused the live connection ({inbox.failure}). Reload the page to try again.</span>
			</p>
		{/if}

		{#if refused.length > 0}
			<p class="flex items-start gap-2 border border-warning/60 bg-warning/10 px-3 py-2 font-sans text-sm">
				<CircleAlert class="mt-0.5 size-4 shrink-0 text-warning" strokeWidth={1.5} aria-hidden="true" />
				<span>
					The server no longer carries {refused.join(', ')}: it was removed on another device. Remove it from
					<a class="link-quiet" href={resolve('/app/topics')}>your topics</a> too.
				</span>
			</p>
		{/if}

		{#if topics.length === 0}
			<div class="grid gap-2 border border-dashed border-hairline-strong p-6" data-testid="inbox-empty">
				<p class="text-sm font-semibold">No topics yet.</p>
				<p class="font-sans text-sm text-fg-muted">
					Messages arrive on topics. <a class="link-quiet" href="{resolve('/app/topics')}#new-topic">Add a topic</a> and give
					its publish key to whatever sends alerts; what it sends shows up here as it arrives.
				</p>
			</div>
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
							Messages <span class="text-phosphor" data-testid="message-count">{visible.length}</span>
						</h2>
						<p
							role="status"
							class="flex items-center gap-2 text-xs text-fg-muted"
							data-testid="live-status"
							data-status={inbox.status}
						>
							<!-- Live: a steady dot with a slow halo, like a signal. Waiting: the dot itself pulses. -->
							<span class="relative flex size-2 shrink-0" aria-hidden="true">
								{#if inbox.status === 'live'}
									<span
										class="absolute inset-0 bg-phosphor opacity-50 motion-safe:animate-ping"
										style="animation-duration: 2s"
									></span>
								{/if}
								<span
									class="relative size-2 {inbox.status === 'live'
										? 'bg-phosphor'
										: inbox.status === 'failed'
											? 'bg-danger'
											: 'bg-warning motion-safe:animate-pulse'}"
								></span>
							</span>
							{#if inbox.status === 'live'}
								Live
							{:else if inbox.status === 'reconnecting'}
								Reconnecting…
							{:else if inbox.status === 'failed'}
								Not connected
							{:else}
								Connecting…
							{/if}
						</p>
					</div>
					<div class="flex items-center gap-2">
						<Label for="topic-filter" class="text-xs text-fg-muted">Filter by topic</Label>
						<select
							id="topic-filter"
							bind:value={filter}
							class="h-8 max-w-[12rem] min-w-0 border border-hairline-strong bg-subtle px-2 text-xs outline-none focus-visible:border-phosphor focus-visible:ring-1 focus-visible:ring-phosphor"
						>
							<option value="all">All unmuted</option>
							{#each unmuted as topic (topic.topic_id)}
								<option value={topic.topic_id}>{topic.name}</option>
							{/each}
						</select>
					</div>
				</div>

				{#if loading && visible.length === 0}
					<Busy message="Opening your messages…" />
				{:else if unmuted.length === 0}
					<p
						class="border border-dashed border-hairline-strong p-6 font-sans text-sm text-fg-muted"
						data-testid="inbox-empty"
					>
						Every topic is muted. Unmute one in <a class="link-quiet" href={resolve('/app/topics')}>your topics</a> to see
						its messages here.
					</p>
				{:else if visible.length === 0}
					<div class="grid gap-3 border border-dashed border-hairline-strong p-6" data-testid="inbox-empty">
						<p class="text-sm font-semibold">
							No messages{chosen === 'all' ? '' : ` in ${names.get(chosen) ?? ''}`}.
						</p>
						<p class="font-sans text-sm text-fg-muted">
							Send one from its card in <a class="link-quiet" href={resolve('/app/topics')}>your topics</a>, or from any
							machine with the topic’s publish key:
						</p>
						<pre class="overflow-x-auto border border-hairline bg-canvas px-3 py-2 text-xs text-fg-muted"><span
								class="text-phosphor">$</span
							> whsp pub {shellWord(
								names.get(chosen === 'all' ? (unmuted[0]?.topic_id ?? '') : chosen) ?? 'alerts'
							)} "backup finished"</pre>
					</div>
				{:else}
					<ol class="grid gap-3" aria-label="Messages">
						{#each shown as message, index (message.id)}
							<li>
								<MessageCard
									{message}
									topicName={names.get(message.topicId) ?? 'unknown topic'}
									deleting={deleting.has(message.id)}
									error={deleteErrors.get(message.id) ?? null}
									ondelete={() => remove(message.topicId, message.id, index)}
									bind:ref={cards[index]}
								/>
							</li>
						{/each}
					</ol>
					{#if visible.length > shown.length}
						<Button variant="outline" onclick={() => (showing += PAGE)}>
							Show older ({visible.length - shown.length} more)
						</Button>
					{/if}
				{/if}

				<!-- The other way to read the same messages: under the list, as an alternative to it, not a step before it. The "or"
				     sits the same distance from the list as from the panel. -->
				{#if !loading && unmuted.length > 0}
					<div class="grid gap-4" data-testid="cli-read">
						<div class="flex items-center gap-3 text-xs text-fg-muted" aria-hidden="true">
							<span class="h-px flex-1 bg-hairline"></span>or<span class="h-px flex-1 bg-hairline"></span>
						</div>
						<CliPanel
							topics={unmuted}
							{counts}
							{chosen}
							muted={topics.length - unmuted.length}
							folded={visible.length > 0}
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
