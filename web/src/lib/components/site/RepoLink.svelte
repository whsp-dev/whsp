<script lang="ts">
	import type { Snippet } from 'svelte';
	import { REPO } from '$lib/site/project';

	// A quiet link to the source repository, among text, or to [path] in it (a file on main, with any #section). [class]
	// adds to it.
	let { path, class: className, children }: { path?: string; class?: string; children: Snippet } = $props();
	const href = $derived(path === undefined ? REPO : `${REPO}/blob/main/${path}`);
</script>

<!-- eslint-disable svelte/no-navigation-without-resolve -- REPO and its files are outside URLs, which resolve() doesn't apply to. -->
<a class={['link-quiet', className]} {href}>{@render children()}</a>
<!-- eslint-enable svelte/no-navigation-without-resolve -->
