<script lang="ts">
	import Check from '@lucide/svelte/icons/check';
	import Copy from '@lucide/svelte/icons/copy';
	import { Button } from '$lib/components/ui/button';
	import { m } from '$lib/paraglide/messages';
	import { cn } from '$lib/utils';

	// Copies [value]; the label names what ("Copy publish key of alerts"), and a status region says it worked. [text] shows the
	// label on the button; [attached] sits flush at the end of a field, its status read out but not shown.
	let {
		value,
		label,
		text = false,
		attached = false
	}: { value: string; label: string; text?: boolean; attached?: boolean } = $props();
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

<span class={cn('inline-flex items-center gap-2', attached && 'self-stretch')}>
	<Button
		variant={attached ? 'ghost' : 'outline'}
		size={text ? 'sm' : 'icon-sm'}
		onclick={copy}
		aria-label={text ? undefined : label}
		title={text ? undefined : label}
		class={cn(attached && 'h-full min-h-8 border-l border-hairline', copied && 'text-phosphor')}
	>
		{#if copied}
			<Check strokeWidth={1.5} aria-hidden="true" />
		{:else}
			<Copy strokeWidth={1.5} aria-hidden="true" />
		{/if}
		{#if text}{copied ? m.app_copy_done() : label}{/if}
	</Button>
	<span role="status" class={cn('text-xs text-fg-muted', (attached || text) && 'sr-only')}>
		{#if copied}{m.app_copy_done()}{:else if failed}{m.app_copy_failed()}{/if}
	</span>
</span>
