<script lang="ts">
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';

	// What the page is doing while the keys are derived and the server answers; a status region reads it out. An action holds its
	// message for at least MIN_BUSY_MS (lib/app/busy.ts), so it never flashes past. Beside a busy button, whose own spinner says
	// it's working, [spinner] is false and the line has the words alone (design/LANGUAGE.md, Busy: one spinner, not two).
	let { message, spinner = true }: { message: string | null; spinner?: boolean } = $props();
</script>

<p role="status" class="flex min-h-5 items-center gap-2 text-xs text-fg-muted">
	{#if message !== null}
		{#if spinner}<LoaderCircle class="size-4 motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />{/if}
		<span>{message}</span>
	{/if}
</p>
