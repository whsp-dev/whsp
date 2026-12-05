<script lang="ts">
	import type { Snippet } from 'svelte';
	import type { HTMLAttributes } from 'svelte/elements';
	import { cn } from '$lib/utils.js';

	// What a list says when it has nothing to show: what it is waiting for and where that comes from, and, when there is one, the
	// command that would fill it (docs: design/LANGUAGE.md, Voice: "Empty states teach").
	let {
		title,
		command,
		children,
		class: className,
		...rest
	}: {
		title: string;
		/** A shell command to try, shown after a prompt. */
		command?: string;
		children?: Snippet;
	} & HTMLAttributes<HTMLDivElement> = $props();
</script>

<div class={cn('grid gap-3 border border-dashed border-hairline-strong p-6', className)} {...rest}>
	<p class="text-sm font-semibold">{title}</p>
	{#if children}
		<p class="font-sans text-sm text-fg-muted">{@render children()}</p>
	{/if}
	{#if command !== undefined}
		<pre class="overflow-x-auto border border-hairline bg-canvas px-3 py-2 text-xs text-fg-muted"><span
				class="text-phosphor">$</span
			> {command}</pre>
	{/if}
</div>
