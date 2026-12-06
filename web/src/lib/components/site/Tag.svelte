<script lang="ts">
	import type { Snippet } from 'svelte';
	import { cn } from '$lib/utils';

	// A status label, sized like the app's chips: `now` (here now: available, or what kind of thing it is) in phosphor, `planned` (not built yet) on a dashed border,
	// `plain` for the rest.
	let {
		tone = 'plain',
		class: className,
		children
	}: { tone?: 'now' | 'planned' | 'plain'; class?: string; children: Snippet } = $props();
</script>

<span
	class={cn(
		'inline-block border border-hairline px-1.5 py-0.5 font-mono text-xs font-normal whitespace-nowrap text-fg-muted',
		tone === 'now' && 'border-phosphor/60 text-phosphor',
		tone === 'planned' && 'border-dashed',
		className
	)}
>
	{@render children()}
</span>
