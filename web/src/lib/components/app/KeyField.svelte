<script lang="ts">
	import { cn } from '$lib/utils';
	import CopyButton from './CopyButton.svelte';

	// A key or id in a hairline well, with its copy button flush at the end.
	let {
		value,
		copyLabel,
		tone = 'plain',
		testid
	}: { value: string; copyLabel: string; tone?: 'plain' | 'accent'; testid?: string } = $props();
</script>

<div class="flex min-w-0 items-stretch border border-hairline bg-subtle">
	<code
		class={cn('min-w-0 flex-1 px-3 py-2 text-xs break-all', tone === 'accent' && 'text-phosphor')}
		data-testid={testid}
	>
		{value}
	</code>
	<CopyButton {value} label={copyLabel} attached />
</div>
