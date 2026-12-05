<script lang="ts">
	import type { Snippet } from 'svelte';

	// A band of the landing page: a full-width hairline above, then the app's content width, with a heading sized like the app's
	// page headings and an optional line of prose under it, as PageHeading sets them. [id] is the section's anchor.
	let {
		id,
		title,
		intro,
		class: className,
		children
	}: { id: string; title: string; intro?: string; class?: string; children: Snippet } = $props();
</script>

<section {id} aria-labelledby="{id}-h" class="border-t border-hairline py-10 sm:py-14">
	<div class="mx-auto max-w-5xl px-4">
		<div class="mb-6 grid gap-3">
			<h2 id="{id}-h" class="text-2xl font-semibold tracking-tight text-balance sm:text-3xl">{title}</h2>
			{#if intro !== undefined}
				<p class="max-w-prose font-sans text-sm leading-relaxed text-fg-muted">{intro}</p>
			{/if}
		</div>
		<div class={className}>{@render children()}</div>
	</div>
</section>
