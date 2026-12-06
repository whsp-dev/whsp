<script lang="ts">
	import type { Snippet } from 'svelte';
	import GithubMark from '$lib/components/site/GithubMark.svelte';
	import NavLink from '$lib/components/site/NavLink.svelte';
	import { REPO } from '$lib/site/project';

	// The site header's link to the source repository: GitHub's mark, then the words.
	let { children }: { children: Snippet } = $props();
</script>

<NavLink href={REPO} class="inline-flex items-center gap-[0.5em]"><GithubMark />{@render children()}</NavLink>
