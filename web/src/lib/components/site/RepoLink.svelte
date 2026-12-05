<script lang="ts">
	import type { Snippet } from 'svelte';
	import { REPO } from '$lib/site/project';

	// A quiet link to the source repository, among text. [class] adds to it.
	let { class: className, children }: { class?: string; children: Snippet } = $props();
</script>

<!-- eslint-disable svelte/no-navigation-without-resolve -- REPO is an outside URL, which resolve() doesn't apply to. -->
<a class={['link-quiet', className]} href={REPO}>{@render children()}</a>
<!-- eslint-enable svelte/no-navigation-without-resolve -->
