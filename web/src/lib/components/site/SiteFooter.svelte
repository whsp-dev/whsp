<script lang="ts">
	import { resolve } from '$app/paths';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
</script>

<!-- The site's footer: what whsp promises, then the legal pages and the source. -->
<footer class="mx-auto grid w-full max-w-5xl gap-2 px-4 py-4 text-center text-xs text-fg-muted">
	<p>End-to-end encrypted: the server never sees your messages or your keys.</p>
	<nav aria-label="Legal and source" class="flex flex-wrap justify-center gap-x-4">
		<a class="inline-block py-1 link-quiet" href={resolve('/privacy')}>Privacy</a>
		<a class="inline-block py-1 link-quiet" href={resolve('/terms')}>Terms</a>
		<a class="inline-block py-1 link-quiet" href={resolve('/delete-account')}>Delete account</a>
		<RepoLink class="inline-block py-1">Source</RepoLink>
	</nav>
</footer>
