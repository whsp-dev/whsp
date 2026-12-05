<script lang="ts">
	import type { HTMLInputAttributes } from 'svelte/elements';
	import { cn, type WithElementRef } from '$lib/utils.js';

	let {
		ref = $bindable(null),
		value = $bindable(),
		class: className,
		...restProps
	}: WithElementRef<
		Omit<HTMLInputAttributes, 'type' | 'files' | 'value'> & {
			type?: Exclude<HTMLInputAttributes['type'], 'file'>;
			value?: string | number | null;
		}
	> = $props();
</script>

<input
	bind:this={ref}
	bind:value
	data-slot="input"
	class={cn(
		'flex h-9 w-full min-w-0 border border-hairline-strong bg-subtle px-3 py-1 text-sm caret-phosphor transition-[color,box-shadow,border-color] outline-none placeholder:text-fg-muted/70 focus-visible:border-phosphor focus-visible:ring-1 focus-visible:ring-phosphor disabled:cursor-not-allowed disabled:opacity-50 aria-invalid:border-danger aria-invalid:ring-danger/20',
		className
	)}
	{...restProps}
/>
