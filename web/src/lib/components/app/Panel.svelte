<script lang="ts">
	import type { Snippet } from 'svelte';
	import { cn } from '$lib/utils';

	// A Precision Terminal frame: a hairline box with the phosphor top rule and a dashed strip naming what's inside.
	let {
		label,
		meta,
		class: className,
		children
	}: { label: string; meta?: string; class?: string; children: Snippet } = $props();
</script>

<div class={cn('border border-t-2 border-hairline border-t-phosphor bg-surface', className)}>
	<div
		class="flex items-center justify-between border-b border-dashed border-hairline px-4 py-2 text-xs text-fg-muted"
		aria-hidden="true"
	>
		<span>{label}</span>
		{#if meta !== undefined}<span>{meta}</span>{/if}
	</div>
	<div class="p-4 sm:p-5">
		{@render children()}
	</div>
</div>
