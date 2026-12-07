<script lang="ts">
	import type { Component, Snippet } from 'svelte';
	import type { HTMLAttributes } from 'svelte/elements';
	import { cn } from '$lib/utils';

	// What closes a page or a list (design/LANGUAGE.md, Quiet text): a dashed hairline, 16 px above a glyph and a note in the quiet
	// ink, from the start edge and never centred. [icon] is the glyph: a lock for what stays sealed, a history for the end of a
	// list, a terminal for a note on the command line.
	let {
		icon: Icon,
		ref = $bindable(null),
		class: className,
		children,
		...rest
	}: {
		icon: Component<{ class?: string; strokeWidth?: number; 'aria-hidden'?: 'true' }>;
		ref?: HTMLParagraphElement | null;
		class?: string;
		children: Snippet;
	} & Omit<HTMLAttributes<HTMLParagraphElement>, 'class' | 'children'> = $props();
</script>

<p
	bind:this={ref}
	class={cn(
		'flex items-start gap-2 border-t border-dashed border-hairline pt-4 text-left font-sans text-xs text-fg-quiet',
		className
	)}
	{...rest}
>
	<Icon class="mt-px size-3.5 shrink-0 text-fg-subtle" strokeWidth={1.5} aria-hidden="true" />
	<span>{@render children()}</span>
</p>
