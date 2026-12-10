<script lang="ts">
	import Eye from '@lucide/svelte/icons/eye';
	import EyeOff from '@lucide/svelte/icons/eye-off';
	import { MASK } from '$lib/app/text';
	import { Button } from '$lib/components/ui/button';
	import { cn } from '$lib/utils';
	import CopyButton from './CopyButton.svelte';
	import Masked from './Masked.svelte';

	// A key or id in a hairline well, with its copy button flush at the end. [conceal] hides what follows its first [conceal.from]
	// characters behind dots (a webhook URL's token), [conceal.hidden] to a screen reader, until its eye, flush before the copy button, shows it; its last
	// [conceal.tail] characters stay shown (a service's `?template=`); [revealed] is bindable,
	// so what repeats the value elsewhere can follow it. Copy always copies the whole value.
	let {
		value,
		copyLabel,
		tone = 'plain',
		testid,
		conceal,
		revealed = $bindable(false)
	}: {
		value: string;
		copyLabel: string;
		tone?: 'plain' | 'accent';
		testid?: string;
		conceal?: { from: number; tail?: number; reveal: string; hide: string; hidden: string };
		revealed?: boolean;
	} = $props();
</script>

<div class="flex min-w-0 items-stretch border border-hairline bg-subtle">
	<code
		class={cn('min-w-0 flex-1 px-3 py-2 text-xs break-all', tone === 'accent' && 'text-phosphor')}
		data-testid={testid}
	>
		{#if conceal === undefined || revealed}{value}{:else}{value.slice(0, conceal.from)}<Masked
				dots={MASK}
				label={(conceal.tail ?? 0) > 0 ? `${conceal.hidden},` : conceal.hidden}
			/>{value.slice(value.length - (conceal.tail ?? 0))}{/if}
	</code>
	{#if conceal !== undefined}
		<Button
			variant="ghost"
			size="icon-sm"
			class="h-full min-h-8 border-l border-hairline"
			onclick={() => (revealed = !revealed)}
			aria-label={revealed ? conceal.hide : conceal.reveal}
			title={revealed ? conceal.hide : conceal.reveal}
		>
			{#if revealed}<EyeOff strokeWidth={1.5} aria-hidden="true" />{:else}<Eye
					strokeWidth={1.5}
					aria-hidden="true"
				/>{/if}
		</Button>
	{/if}
	<CopyButton {value} label={copyLabel} attached />
</div>
