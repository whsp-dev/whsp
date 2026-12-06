<script lang="ts">
	import ChevronDown from '@lucide/svelte/icons/chevron-down';
	import { Label } from '$lib/components/ui/label';

	// A compact choice above a list or in a setting row, with its label beside it: the inbox's filters and the language
	// switcher. The browser's own arrow sits against the border in some engines and away from it in others: ours is drawn
	// instead, with the same room after it everywhere.
	let {
		id,
		label,
		value = $bindable(),
		options,
		onchange
	}: {
		id: string;
		label: string;
		value: string;
		options: readonly { value: string; label: string; lang?: string; translate?: 'yes' | 'no' }[];
		onchange?: (value: string) => void;
	} = $props();
</script>

<div class="flex min-w-0 items-center gap-2">
	<Label for={id} class="shrink-0 text-xs text-fg-muted">{label}</Label>
	<div class="relative min-w-0">
		<select
			{id}
			bind:value
			onchange={(event) => onchange?.(event.currentTarget.value)}
			class="h-8 w-full max-w-[12rem] min-w-0 cursor-pointer appearance-none truncate border border-hairline-strong bg-subtle pr-8 pl-2 text-xs text-fg outline-none focus-visible:border-phosphor focus-visible:ring-1 focus-visible:ring-phosphor"
		>
			{#each options as option (option.value)}
				<option value={option.value} lang={option.lang} translate={option.translate}>{option.label}</option>
			{/each}
		</select>
		<ChevronDown
			aria-hidden="true"
			class="pointer-events-none absolute top-1/2 right-2.5 size-[1.15em] -translate-y-1/2 text-xs text-fg-muted"
			strokeWidth={1.5}
		/>
	</div>
</div>
