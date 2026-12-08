<script lang="ts">
	import type { Snippet } from 'svelte';
	import type { HTMLAttributes } from 'svelte/elements';
	import { cn } from '$lib/utils';

	// Help for one control (design/LANGUAGE.md, Quiet text): Inter 12/16 in the quiet ink, from the control's left edge. [danger]
	// takes its place to say why the field's value won't do, read out at once. Pass [id] for the control's aria-describedby.
	let {
		danger = false,
		class: className,
		children,
		...rest
	}: {
		danger?: boolean;
		class?: string;
		children: Snippet;
	} & Omit<HTMLAttributes<HTMLParagraphElement>, 'class' | 'children'> = $props();
</script>

<p
	class={cn('text-left font-sans text-xs', danger ? 'text-danger' : 'text-fg-quiet', className)}
	role={danger ? 'alert' : undefined}
	{...rest}
>
	{@render children()}
</p>
