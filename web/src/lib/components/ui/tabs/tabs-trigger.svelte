<script lang="ts">
	import { Tabs as TabsPrimitive } from 'bits-ui';
	import { cn } from '$lib/utils.js';

	// The app's tab: muted until picked, then underlined in phosphor. It takes the size of the text around it.
	let { ref = $bindable(null), class: className, ...restProps }: TabsPrimitive.TriggerProps = $props();
</script>

<TabsPrimitive.Trigger
	bind:ref
	data-slot="tabs-trigger"
	class={cn(
		'flex items-center gap-1.5 border-b-2 border-transparent px-3 py-1.5 whitespace-nowrap text-fg-muted outline-none hover:text-fg focus-visible:ring-1 focus-visible:ring-phosphor focus-visible:ring-inset disabled:pointer-events-none disabled:opacity-50 data-[state=active]:border-phosphor data-[state=active]:text-fg',
		className
	)}
	{...restProps}
/>
