<script lang="ts">
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';

	// What the page is doing while the keys are derived and the server answers; a status region reads it out. Once shown it stays
	// for at least MIN_MS, so a quick answer doesn't flash it past too fast to read.
	let { message }: { message: string | null } = $props();

	const MIN_MS = 700;
	let shown = $state<string | null>(null);
	let since = 0;

	$effect(() => {
		const next = message;
		if (next !== null) {
			if (shown === null) since = Date.now();
			shown = next;
			return;
		}
		const left = MIN_MS - (Date.now() - since);
		if (left <= 0) {
			shown = null;
			return;
		}
		const timer = setTimeout(() => (shown = null), left);
		return () => clearTimeout(timer);
	});
</script>

<p role="status" class="flex min-h-5 items-center gap-2 text-xs text-fg-muted">
	{#if shown !== null}
		<LoaderCircle class="size-4 motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />
		<span>{shown}</span>
	{/if}
</p>
