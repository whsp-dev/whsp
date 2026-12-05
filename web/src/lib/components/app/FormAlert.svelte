<script lang="ts">
	import Notice from './Notice.svelte';

	// A refusal under a form, read out as soon as it appears.
	let { message }: { message: string | null } = $props();
</script>

<div role="alert" class="empty:hidden">
	{#if message !== null}
		<Notice tone="danger">{message}</Notice>
	{/if}
</div>
