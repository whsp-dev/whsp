<script lang="ts">
	import type { Snippet } from 'svelte';

	// A page's h1 with a block cursor, and [step] above it for a page in parts. [heading] lets a page move focus to it.
	let {
		step,
		title,
		heading = $bindable(null),
		children
	}: { step?: string; title: string; heading?: HTMLHeadingElement | null; children?: Snippet } = $props();
</script>

<div class="grid gap-3">
	{#if step}<p class="text-xs text-fg-muted">{step}</p>{/if}
	<h1 bind:this={heading} tabindex="-1" class="text-2xl font-semibold tracking-tight outline-none sm:text-3xl">
		{title}<span
			class="ml-1 inline-block h-[0.9em] w-[0.5em] translate-y-[0.1em] bg-phosphor motion-safe:cursor-blink"
			aria-hidden="true"
		></span>
	</h1>
	{#if children}
		<div class="max-w-prose font-sans text-sm leading-relaxed text-fg-muted">{@render children()}</div>
	{/if}
</div>
