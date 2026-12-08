<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import { isFull } from '$lib/app/devices';
	import { m } from '$lib/paraglide/messages';
	import { cn } from '$lib/utils';

	// How many places for notifications the account uses of the server's cap (design/devices.html): one segment per place, like the
	// password meter, phosphor while there's room and amber when full; past [SEGMENTS_UP_TO] places, the words alone, which also say
	// it to a screen reader (the segments are drawing). With no cap ([max] null) it says "of ∞" and never fills.
	let { count, max }: { count: number; max: number | null } = $props();

	const SEGMENTS_UP_TO = 20;
	const full = $derived(isFull(count, max));
</script>

<div class="grid gap-2">
	{#if max !== null && max <= SEGMENTS_UP_TO}
		<div class="grid h-1 gap-1" style="grid-template-columns: repeat({max}, minmax(0, 1fr))" aria-hidden="true">
			{#each { length: max }, i (i)}
				<span class={cn('h-full', i < count ? (full ? 'bg-warning' : 'bg-phosphor') : 'bg-hairline')}></span>
			{/each}
		</div>
	{/if}
	<p class="flex justify-between gap-3 text-xs text-fg-muted" data-testid="device-count">
		<span>
			{#if max === null}
				<ParaglideMessage message={m.account_devices_count_unlimited} inputs={{ count }}>
					{#snippet strong({ children }: Markup)}<b class="font-medium text-fg">{@render children?.()}</b>{/snippet}
				</ParaglideMessage>
			{:else}
				<ParaglideMessage message={m.account_devices_count} inputs={{ count, max }}>
					{#snippet strong({ children }: Markup)}<b class="font-medium text-fg">{@render children?.()}</b>{/snippet}
				</ParaglideMessage>
			{/if}
		</span>
		<span class={cn(full && 'text-warning')}>
			{#if max === null}
				{m.account_devices_no_limit()}
			{:else if full}
				{m.account_devices_full()}
			{:else}
				{m.account_devices_free({ free: max - count })}
			{/if}
		</span>
	</p>
</div>
