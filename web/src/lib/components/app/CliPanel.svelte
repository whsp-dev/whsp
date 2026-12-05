<script lang="ts">
	import Terminal from '@lucide/svelte/icons/terminal';
	import { page } from '$app/state';
	import { loadedCount, loginCommand, shellWord } from '$lib/app/compose';
	import CopyButton from './CopyButton.svelte';

	// The other way to read the inbox: the same messages in a terminal with the whsp CLI. Signing in comes first (a fresh machine's
	// `whsp sub` has nothing to follow), then every unmuted topic at once or one of them, each a line to copy. Muted topics aren't
	// offered: listing them here would undo muting. Open in full while the inbox is empty, folded to one line once it has messages.
	let {
		topics,
		counts,
		partial,
		chosen,
		muted,
		folded
	}: {
		/** The unmuted topics, as the inbox lists them. */
		topics: readonly { topic_id: string; name: string }[];
		/** How many messages of each topic are loaded, by topic id. */
		counts: ReadonlyMap<string, number>;
		/** Whether older messages are left on the server, so the counts are only what's loaded. */
		partial: boolean;
		/** The inbox's filter: `all`, or the topic id it shows. */
		chosen: string;
		/** How many topics are muted. */
		muted: number;
		folded: boolean;
	} = $props();

	const login = $derived(loginCommand(page.url.origin));
</script>

{#snippet line(command: string, label: string)}
	<div class="flex min-w-0 flex-1 items-stretch border border-hairline bg-subtle">
		<code class="min-w-0 flex-1 px-3 py-1.5 break-all text-fg">
			<span class="text-phosphor" aria-hidden="true">$</span>
			{command}
		</code>
		<CopyButton value={command} {label} attached />
	</div>
{/snippet}

{#snippet steps()}
	<ol class="grid gap-4 p-3 text-xs">
		<li class="grid gap-1.5">
			<p class="flex items-baseline gap-2 font-sans text-fg-muted">
				<span class="font-mono text-phosphor" aria-hidden="true">1</span>
				Sign this machine in, once: it asks this browser to approve.
			</p>
			{@render line(login, 'Copy the whsp login line')}
		</li>
		<li class="grid gap-1.5">
			<p class="flex items-baseline gap-2 font-sans text-fg-muted">
				<span class="font-mono text-phosphor" aria-hidden="true">2</span>
				Follow every unmuted topic, live:
			</p>
			{@render line('whsp sub', 'Copy whsp sub')}
			<p class="mt-1 font-sans text-fg-muted">or one topic:</p>
			<ul class="grid gap-1.5" aria-label="One topic at a time">
				{#each topics as topic (topic.topic_id)}
					{@const command = `whsp sub ${shellWord(topic.name)}`}
					<li
						class="flex flex-wrap items-center gap-x-3 gap-y-1 transition-opacity data-[dim=true]:opacity-60"
						data-dim={chosen !== 'all' && chosen !== topic.topic_id}
						data-testid="cli-topic"
					>
						{@render line(command, `Copy whsp sub for ${topic.name}`)}
						<span class="w-24 shrink-0 text-fg-muted tabular-nums" data-testid="cli-topic-count">
							{loadedCount(counts.get(topic.topic_id) ?? 0, partial)}
						</span>
					</li>
				{/each}
			</ul>
		</li>
	</ol>
	<p class="border-t border-dashed border-hairline px-3 py-2 font-sans text-xs leading-relaxed text-fg-muted">
		{#if muted > 0}
			{muted === 1 ? 'The muted topic stays' : `The ${muted} muted topics stay`} out of
			<code class="font-mono">whsp sub</code>, but <code class="font-mono">whsp sub &lt;name&gt;</code> still reads one.
		{/if}
		Add <code class="font-mono">--once</code> to print what's stored and exit, or
		<code class="font-mono">--json</code> for scripts.
	</p>
{/snippet}

{#if folded}
	<details class="group border border-hairline bg-canvas" data-testid="cli-panel">
		<summary
			class="flex cursor-pointer flex-wrap items-center gap-x-3 gap-y-1 px-3 py-2 text-xs outline-none select-none hover:bg-subtle focus-visible:ring-1 focus-visible:ring-phosphor focus-visible:ring-inset"
		>
			<Terminal class="size-3.5 shrink-0 text-fg-muted" strokeWidth={1.5} aria-hidden="true" />
			<span class="font-sans text-fg-muted">Read these in a terminal:</span>
			<code class="text-fg"><span class="text-phosphor" aria-hidden="true">$</span> whsp sub</code>
			<span class="ml-auto text-fg-muted underline-offset-4 group-open:hidden hover:underline">Show the steps</span>
			<span class="ml-auto hidden text-fg-muted group-open:inline">Hide the steps</span>
		</summary>
		<div class="border-t border-dashed border-hairline">{@render steps()}</div>
	</details>
{:else}
	<section class="border border-hairline bg-canvas" aria-labelledby="cli-panel-heading" data-testid="cli-panel">
		<h2
			id="cli-panel-heading"
			class="flex items-center gap-2 border-b border-dashed border-hairline px-3 py-2 text-xs tracking-widest text-fg-muted uppercase"
		>
			<Terminal class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
			Read in a terminal
		</h2>
		{@render steps()}
	</section>
{/if}
