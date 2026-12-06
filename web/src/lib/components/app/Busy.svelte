<script lang="ts">
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';

	// What the page is doing while the keys are derived and the server answers; a status region reads it out. An action holds its
	// message for at least MIN_BUSY_MS (lib/app/busy.ts), so it never flashes past.
	let { message }: { message: string | null } = $props();
</script>

<p role="status" class="flex min-h-5 items-center gap-2 text-xs text-fg-muted">
	{#if message !== null}
		<LoaderCircle class="size-4 motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />
		<span>{message}</span>
	{/if}
</p>
