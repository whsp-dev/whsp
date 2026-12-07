<script lang="ts">
	import ChevronDown from '@lucide/svelte/icons/chevron-down';
	import type CircleAlert from '@lucide/svelte/icons/circle-alert';
	import { Label } from '$lib/components/ui/label';

	// A compact choice above a list or in a setting row, with its label beside it: the inbox's filters and the language
	// switcher. The browser's own arrow sits against the border in some engines and away from it in others: ours is drawn
	// instead, with the same room after it everywhere. Options that share a `group` are listed under it (an `optgroup`), after
	// the ones with none; an `icon` goes before the chosen value while the list is closed (the inbox's bell-off for a muted topic).
	interface Option {
		value: string;
		label: string;
		group?: string;
		lang?: string;
		translate?: 'yes' | 'no';
	}
	let {
		id,
		label,
		value = $bindable(),
		options,
		icon,
		onchange
	}: {
		id: string;
		label: string;
		value: string;
		options: readonly Option[];
		icon?: typeof CircleAlert;
		onchange?: (value: string) => void;
	} = $props();

	const loose = $derived(options.filter((o) => o.group === undefined));
	const groups = $derived(
		[...new Set(options.flatMap((o) => (o.group === undefined ? [] : [o.group])))].map((name) => ({
			name,
			options: options.filter((o) => o.group === name)
		}))
	);
</script>

{#snippet item(option: Option)}
	<option value={option.value} lang={option.lang} translate={option.translate}>{option.label}</option>
{/snippet}

<div class="flex min-w-0 items-center gap-2">
	<Label for={id} class="shrink-0">{label}</Label>
	<div class="relative min-w-0">
		{#if icon}
			{@const Icon = icon}
			<Icon
				aria-hidden="true"
				class="pointer-events-none absolute top-1/2 left-2 size-[1.15em] -translate-y-1/2 text-xs text-fg-muted"
				strokeWidth={1.5}
				data-testid="{id}-icon"
			/>
		{/if}
		<select
			{id}
			bind:value
			onchange={(event) => onchange?.(event.currentTarget.value)}
			class={[
				'h-8 w-full max-w-[12rem] min-w-0 cursor-pointer appearance-none truncate border border-hairline-strong bg-subtle pr-8 text-xs text-fg outline-none focus-visible:border-phosphor focus-visible:ring-1 focus-visible:ring-phosphor',
				icon ? 'pl-7' : 'pl-2'
			]}
		>
			{#each loose as option (option.value)}
				{@render item(option)}
			{/each}
			{#each groups as group (group.name)}
				<optgroup label={group.name}>
					{#each group.options as option (option.value)}
						{@render item(option)}
					{/each}
				</optgroup>
			{/each}
		</select>
		<ChevronDown
			aria-hidden="true"
			class="pointer-events-none absolute top-1/2 right-2.5 size-[1.15em] -translate-y-1/2 text-xs text-fg-muted"
			strokeWidth={1.5}
		/>
	</div>
</div>
