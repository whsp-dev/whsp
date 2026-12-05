<script lang="ts">
	import type { InboxStatus } from '$lib/app/inbox.svelte';
	import { m } from '$lib/paraglide/messages';

	// The inbox's connection, read out when it changes. Live: a steady dot with a slow halo, like a signal. Waiting: the dot itself
	// pulses. Failed: a still danger dot. With less motion, all three hold still.
	let { status }: { status: InboxStatus } = $props();
</script>

<p role="status" class="flex items-center gap-2 text-xs text-fg-muted" data-testid="live-status" data-status={status}>
	<span class="relative flex size-2 shrink-0" aria-hidden="true">
		{#if status === 'live'}
			<span class="absolute inset-0 bg-phosphor opacity-50 motion-safe:animate-ping" style="animation-duration: 2s"
			></span>
		{/if}
		<span
			class="relative size-2 {status === 'live'
				? 'bg-phosphor'
				: status === 'failed'
					? 'bg-danger'
					: 'bg-warning motion-safe:animate-pulse'}"
		></span>
	</span>
	{#if status === 'live'}
		{m.inbox_live()}
	{:else if status === 'reconnecting'}
		{m.inbox_live_reconnecting()}
	{:else if status === 'failed'}
		{m.inbox_live_failed()}
	{:else}
		{m.inbox_live_connecting()}
	{/if}
</p>
