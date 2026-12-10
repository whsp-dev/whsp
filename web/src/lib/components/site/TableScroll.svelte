<script lang="ts">
	import type { Snippet } from 'svelte';

	// A table in a document's prose (Prose styles it), named by [label]: wider than a phone, it scrolls sideways, so it is a
	// region the keyboard can reach and scroll.
	let { label, children }: { label: string; children: Snippet } = $props();
</script>

<!-- svelte-ignore a11y_no_noninteractive_tabindex -->
<div class="table-scroll" role="region" aria-label={label} tabindex="0">{@render children()}</div>
