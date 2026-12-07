<script lang="ts">
	import BellOff from '@lucide/svelte/icons/bell-off';
	import Check from '@lucide/svelte/icons/check';
	import CircleAlert from '@lucide/svelte/icons/circle-alert';
	import type { Snippet } from 'svelte';
	import type { HTMLAttributes } from 'svelte/elements';
	import { cn } from '$lib/utils.js';

	// A notice in the flow of a page (design/LANGUAGE.md, Alerts; the app's `FormAlert`): something went wrong (`danger`), needs
	// watching (`warning`), or is worth turning on (`accent`). Each tone draws its line at 60 % and its fill at 10 %;
	// its icon is a circled `!` (a check for `accent`) unless the caller names what it's about. Solid for a fact that stays until
	// acted on, dashed for a passing state (the connection coming back), which drops the icon and the fill. `muted` is a choice
	// the reader made (the inbox showing a muted topic): the muted look, a dashed strong hairline with no fill, the words in
	// fg-muted after a bell-off. An action, if any, sits at the end of the line. The caller gives it a role: `alert` when it must be
	// read out at once.
	let {
		tone,
		dashed = false,
		icon,
		children,
		action,
		class: className,
		...rest
	}: {
		tone: 'danger' | 'warning' | 'accent' | 'muted';
		dashed?: boolean;
		icon?: typeof CircleAlert;
		children: Snippet;
		action?: Snippet;
	} & HTMLAttributes<HTMLDivElement> = $props();

	const tints = {
		danger: { line: 'border-danger/60', fill: 'bg-danger/10', icon: 'text-danger' },
		warning: { line: 'border-warning/60', fill: 'bg-warning/10', icon: 'text-warning' },
		accent: { line: 'border-phosphor/60', fill: 'bg-phosphor/10', icon: 'text-phosphor' },
		muted: { line: 'border-hairline-strong', fill: '', icon: 'text-fg-muted' }
	};
	const tint = $derived(tints[tone]);
	const Icon = $derived(icon ?? (tone === 'accent' ? Check : tone === 'muted' ? BellOff : CircleAlert));
	const frame = $derived(
		dashed || tone === 'muted' ? `border-dashed text-fg-muted ${tint.line}` : `text-fg ${tint.line} ${tint.fill}`
	);
</script>

<div
	class={cn('flex flex-wrap items-center justify-between gap-3 border px-3 py-2 font-sans text-sm', frame, className)}
	{...rest}
>
	<p class="flex min-w-0 flex-1 basis-60 items-start gap-2">
		{#if !dashed || tone === 'muted'}
			<Icon class="mt-0.5 size-4 shrink-0 {tint.icon}" strokeWidth={1.5} aria-hidden="true" />
		{/if}
		<span>{@render children()}</span>
	</p>
	{#if action}
		{@render action()}
	{/if}
</div>
