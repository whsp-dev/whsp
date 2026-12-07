<script lang="ts">
	import type { Snippet } from 'svelte';
	import type { HTMLAttributes } from 'svelte/elements';
	import { cn } from '$lib/utils';

	// A Precision Terminal frame: a hairline box with a top rule and a dashed strip naming what's inside. The rule is phosphor when
	// [active] (the default), else the strong hairline, as a card at rest. The strip is decoration unless [labelled], when it
	// names the frame for screen readers too. [footer] sits under the body behind a dashed divider; [bodyClass] adjusts the body.
	// [ref] is the frame's element, for a page that watches it.
	let {
		label,
		meta,
		active = true,
		labelled = false,
		class: className,
		bodyClass,
		children,
		footer,
		ref = $bindable(),
		...rest
	}: {
		label: string;
		meta?: string;
		active?: boolean;
		labelled?: boolean;
		class?: string;
		bodyClass?: string;
		children: Snippet;
		footer?: Snippet;
		ref?: HTMLDivElement | undefined;
	} & Omit<HTMLAttributes<HTMLDivElement>, 'class' | 'children'> = $props();
</script>

<div
	bind:this={ref}
	class={cn(
		'border border-t-2 border-hairline bg-surface transition-colors duration-300 motion-reduce:transition-none',
		active ? 'border-t-phosphor' : 'border-t-hairline-strong',
		(footer !== undefined || bodyClass !== undefined) && 'flex flex-col',
		className
	)}
	{...rest}
>
	<div
		class="flex items-center justify-between gap-3 border-b border-dashed border-hairline px-4 py-2 text-xs text-fg-muted"
		aria-hidden={labelled ? undefined : 'true'}
	>
		<span class="whitespace-nowrap">{label}</span>
		{#if meta !== undefined}<span class="text-right text-fg-quiet">{meta}</span>{/if}
	</div>
	<div class={cn('p-4 sm:p-5', bodyClass)}>
		{@render children()}
	</div>
	{#if footer !== undefined}
		<div class="border-t border-dashed border-hairline">{@render footer()}</div>
	{/if}
</div>
