<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import Terminal from '@lucide/svelte/icons/terminal';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import { page } from '$app/state';
	import { loadedCount, loginCommand, shellWord } from '$lib/app/compose';
	import { m } from '$lib/paraglide/messages';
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

<!-- Every line is the box's full width, so they line up; a topic's count sits inside its line, before the copy button. -->
{#snippet line(command: string, label: string, count?: string)}
	<div class="flex min-w-0 flex-1 items-stretch border border-hairline bg-subtle">
		<code class="min-w-0 flex-1 px-3 py-1.5 break-all text-fg">
			<span class="text-phosphor" aria-hidden="true">$</span>
			{command}
		</code>
		{#if count !== undefined}
			<span
				class="shrink-0 self-center px-3 whitespace-nowrap text-fg-muted tabular-nums"
				data-testid="cli-topic-count"
			>
				{count}
			</span>
		{/if}
		<CopyButton value={command} {label} attached />
	</div>
{/snippet}

{#snippet steps()}
	<ol class="grid gap-4 p-3 text-xs">
		<li class="grid gap-1.5">
			<p class="flex items-baseline gap-2 font-sans text-fg-muted">
				<span class="font-mono text-phosphor" aria-hidden="true">1</span>
				{m.cli_step_login()}
			</p>
			{@render line(login, m.cli_copy_login({ command: 'whsp login' }))}
		</li>
		<li class="grid gap-1.5">
			<p class="flex items-baseline gap-2 font-sans text-fg-muted">
				<span class="font-mono text-phosphor" aria-hidden="true">2</span>
				{m.cli_step_follow()}
			</p>
			{@render line('whsp sub', m.cli_copy_command({ command: 'whsp sub' }))}
			<p class="mt-1 font-sans text-fg-muted">{m.cli_one_topic()}</p>
			<ul class="grid gap-1.5" aria-label={m.cli_one_topic_label()}>
				{#each topics as topic (topic.topic_id)}
					{@const command = `whsp sub ${shellWord(topic.name)}`}
					<li
						class="flex transition-opacity data-[dim=true]:opacity-60"
						data-dim={chosen !== 'all' && chosen !== topic.topic_id}
						data-testid="cli-topic"
					>
						{@render line(
							command,
							m.cli_copy_topic({ command: 'whsp sub', name: topic.name }),
							loadedCount(counts.get(topic.topic_id) ?? 0, partial)
						)}
					</li>
				{/each}
			</ul>
		</li>
	</ol>
	<p class="border-t border-dashed border-hairline px-3 py-2 font-sans text-xs leading-relaxed text-fg-muted">
		{#if muted > 0}
			<ParaglideMessage
				message={m.cli_muted_note}
				inputs={{ count: muted, command: 'whsp sub', one: 'whsp sub <name>' }}
			>
				{#snippet code({ children }: Markup)}<code class="font-mono">{@render children?.()}</code>{/snippet}
			</ParaglideMessage>
		{/if}
		<ParaglideMessage message={m.cli_flags_note} inputs={{ once: '--once', json: '--json' }}>
			{#snippet code({ children }: Markup)}<code class="font-mono">{@render children?.()}</code>{/snippet}
		</ParaglideMessage>
	</p>
{/snippet}

{#if folded}
	<details class="group border border-hairline bg-canvas" data-testid="cli-panel">
		<summary
			class="flex cursor-pointer flex-wrap items-center gap-x-3 gap-y-1 px-3 py-2 text-xs outline-none select-none hover:bg-subtle focus-visible:ring-1 focus-visible:ring-phosphor focus-visible:ring-inset"
		>
			<Terminal class="size-3.5 shrink-0 text-fg-muted" strokeWidth={1.5} aria-hidden="true" />
			<span class="font-sans text-fg-muted">{m.cli_read_these()}</span>
			<code class="text-fg"><span class="text-phosphor" aria-hidden="true">$</span> whsp sub</code>
			<span class="ml-auto text-fg-muted underline-offset-4 group-open:hidden hover:underline">
				{m.cli_show_steps()}
			</span>
			<span class="ml-auto hidden text-fg-muted group-open:inline">{m.cli_hide_steps()}</span>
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
			{m.cli_heading()}
		</h2>
		{@render steps()}
	</section>
{/if}
