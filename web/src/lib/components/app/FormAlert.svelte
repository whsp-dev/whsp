<script lang="ts">
	import CircleAlert from '@lucide/svelte/icons/circle-alert';

	// A refusal under a form, read out as soon as it appears.
	let { message }: { message: string | null } = $props();
</script>

<div role="alert" class="empty:hidden">
	{#if message !== null}
		<p class="flex items-start gap-2 border border-danger/60 bg-danger/10 px-3 py-2 font-sans text-sm text-fg">
			<CircleAlert class="mt-0.5 size-4 shrink-0 text-danger" strokeWidth={1.5} aria-hidden="true" />
			<span>{message}</span>
		</p>
	{/if}
</div>
