<script lang="ts">
	import Check from '@lucide/svelte/icons/check';
	import Copy from '@lucide/svelte/icons/copy';
	import { Button } from '$lib/components/ui/button';

	// Copies [value]; the label names what ("Copy publish key for alerts"), and a status region says it worked.
	let { value, label, text = false }: { value: string; label: string; text?: boolean } = $props();
	let copied = $state(false);
	let failed = $state(false);
	let timer: ReturnType<typeof setTimeout> | undefined;

	async function copy() {
		clearTimeout(timer);
		try {
			await navigator.clipboard.writeText(value);
			copied = true;
			failed = false;
		} catch {
			failed = true;
		}
		timer = setTimeout(() => {
			copied = false;
			failed = false;
		}, 2000);
	}
</script>

<span class="inline-flex items-center gap-2">
	<Button
		variant="outline"
		size={text ? 'sm' : 'icon-sm'}
		onclick={copy}
		aria-label={text ? undefined : label}
		title={text ? undefined : label}
	>
		{#if copied}
			<Check strokeWidth={1.5} aria-hidden="true" />
		{:else}
			<Copy strokeWidth={1.5} aria-hidden="true" />
		{/if}
		{#if text}{label}{/if}
	</Button>
	<span role="status" class="text-xs text-fg-muted">
		{#if copied}Copied{:else if failed}Copy failed: select the text instead{/if}
	</span>
</span>
