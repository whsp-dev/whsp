<script lang="ts">
	import CircleAlert from '@lucide/svelte/icons/circle-alert';
	import type { Snippet } from 'svelte';
	import type { HTMLAttributes } from 'svelte/elements';
	import { cn } from '$lib/utils.js';

	// A notice in the flow of a page: something went wrong (`danger`), needs watching (`warning`) or is worth turning on (`info`,
	// in the accent). Solid for a fact that stays until acted on, dashed for a passing state (the connection coming back), which
	// drops the icon and the fill. An action, if any, sits at the end of the line. The caller gives it a role: `alert` when it must
	// be read out at once.
	let {
		tone,
		dashed = false,
		icon: Icon = CircleAlert,
		children,
		action,
		class: className,
		...rest
	}: {
		tone: 'danger' | 'warning' | 'info';
		dashed?: boolean;
		icon?: typeof CircleAlert;
		children: Snippet;
		action?: Snippet;
	} & HTMLAttributes<HTMLDivElement> = $props();

	const tints = {
		danger: { line: 'border-danger/60', fill: 'bg-danger/10', icon: 'text-danger' },
		warning: { line: 'border-warning/60', fill: 'bg-warning/10', icon: 'text-warning' },
		info: { line: 'border-phosphor/40', fill: 'bg-phosphor-muted', icon: 'text-phosphor' }
	};
	const tint = $derived(tints[tone]);
	const frame = $derived(dashed ? `border-dashed text-fg-muted ${tint.line}` : `text-fg ${tint.line} ${tint.fill}`);
</script>

<div
	class={cn('flex flex-wrap items-center justify-between gap-3 border px-3 py-2 font-sans text-sm', frame, className)}
	{...rest}
>
	<p class="flex min-w-0 flex-1 basis-60 items-start gap-2">
		{#if !dashed}
			<Icon class="mt-0.5 size-4 shrink-0 {tint.icon}" strokeWidth={1.5} aria-hidden="true" />
		{/if}
		<span>{@render children()}</span>
	</p>
	{#if action}
		{@render action()}
	{/if}
</div>
