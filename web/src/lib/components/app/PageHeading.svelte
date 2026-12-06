<script lang="ts">
	import type { Snippet } from 'svelte';
	import Cursor from './Cursor.svelte';

	// A page's h1 with a block cursor, and [step] above it for a page in parts. [heading] lets a page move focus to it.
	let {
		step,
		title,
		heading = $bindable(null),
		children
	}: { step?: string; title: string; heading?: HTMLHeadingElement | null; children?: Snippet } = $props();

	// The last word keeps the cursor with it, so the cursor never wraps onto a line of its own.
	const lastSpace = $derived(title.lastIndexOf(' '));
	const lead = $derived(title.slice(0, lastSpace + 1));
	const lastWord = $derived(title.slice(lastSpace + 1));
</script>

<div class="grid gap-3">
	{#if step}<p class="text-xs text-fg-muted">{step}</p>{/if}
	<h1
		bind:this={heading}
		tabindex="-1"
		class="text-2xl font-semibold tracking-tight wrap-break-word hyphens-auto outline-none sm:text-3xl"
	>
		{lead}<span class="whitespace-nowrap">{lastWord}<Cursor gap /></span>
	</h1>
	{#if children}
		<div class="max-w-prose font-sans text-sm leading-relaxed text-fg-muted">{@render children()}</div>
	{/if}
</div>
