<script lang="ts">
	import type { Snippet } from 'svelte';

	// A link in the site header: small capitals, muted until hovered. [class] adds to it (`hidden md:inline` for a link the phone
	// layout leaves out).
	let { href, class: className, children }: { href: string; class?: string; children: Snippet } = $props();
</script>

<!-- eslint-disable svelte/no-navigation-without-resolve -- The page that uses it resolves [href], or passes a fragment or an outside URL. -->
<a
	{href}
	class={[
		'border-b-2 border-transparent px-2 py-1 text-xs tracking-widest text-fg-muted uppercase hover:text-fg focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none sm:px-3',
		className
	]}
>
	{@render children()}
</a>
<!-- eslint-enable svelte/no-navigation-without-resolve -->
