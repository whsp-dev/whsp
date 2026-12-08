<script lang="ts" generics="T extends string">
	import type { Component, Snippet } from 'svelte';
	import { Label } from '$lib/components/ui/label';
	import { cn } from '$lib/utils';
	import FieldHint from './FieldHint.svelte';

	// One answer out of a few equal ones, each a card with its name, a glyph and a sentence or two on what it means
	// (design/webhooks.md: how a topic receives messages). A radio group underneath, so arrows move between the cards and the
	// legend names the group; nothing is framed as the better choice. Picked: the strong hairline on the elevated surface, a
	// phosphor square in the radio's box and the glyph in phosphor. Side by side from 640 px, stacked below. [hint] is help for
	// the whole choice, under the cards.
	let {
		legend,
		name,
		value = $bindable(),
		options,
		disabled = false,
		hint,
		class: className
	}: {
		legend: string;
		name: string;
		value: T;
		options: {
			value: T;
			label: string;
			icon: Component<{ class?: string; strokeWidth?: number; 'aria-hidden'?: 'true' }>;
			description: Snippet;
		}[];
		disabled?: boolean;
		hint?: Snippet;
		class?: string;
	} = $props();
</script>

<fieldset
	class={cn('grid min-w-0 gap-2', className)}
	aria-describedby={hint === undefined ? undefined : `${name}-hint`}
>
	<!-- The label's look, as the legend the group needs. -->
	<Label class="mb-2">
		{#snippet child({ props })}<legend {...props}>{legend}</legend>{/snippet}
	</Label>
	<div class="grid gap-2 sm:grid-cols-2">
		{#each options as option (option.value)}
			{@const id = `${name}-${option.value}`}
			<label
				for={id}
				class="group grid cursor-pointer grid-cols-[auto_minmax(0,1fr)] gap-x-2.5 gap-y-1 border border-hairline bg-subtle px-3 py-2.5 text-sm transition-[border-color,background-color] hover:border-hairline-strong has-checked:border-hairline-strong has-checked:bg-elevated has-focus-visible:ring-1 has-focus-visible:ring-phosphor has-disabled:cursor-not-allowed has-disabled:opacity-50"
			>
				<input
					{id}
					type="radio"
					{name}
					value={option.value}
					bind:group={value}
					{disabled}
					class="mt-[calc((1lh-1em)/2)] grid size-[1em] shrink-0 cursor-pointer appearance-none place-items-center border border-hairline-strong outline-none after:size-[0.43em] after:bg-phosphor after:opacity-0 checked:after:opacity-100 disabled:cursor-not-allowed"
					aria-labelledby={`${id}-label`}
					aria-describedby={`${id}-description`}
				/>
				<!-- The card's name is its label alone; the sentence under it is its description, read once, after it. -->
				<span id={`${id}-label`} class="flex items-center gap-1.5 font-medium">
					<option.icon
						class="size-[1em] text-fg-muted group-has-checked:text-phosphor"
						strokeWidth={1.5}
						aria-hidden="true"
					/>
					{option.label}
				</span>
				<span id={`${id}-description`} class="col-start-2 font-sans text-xs text-fg-muted">
					{@render option.description()}
				</span>
			</label>
		{/each}
	</div>
	{#if hint !== undefined}
		<FieldHint id={`${name}-hint`}>{@render hint()}</FieldHint>
	{/if}
</fieldset>
