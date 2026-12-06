<script lang="ts">
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { m } from '$lib/paraglide/messages';
	import { siteHref } from '$lib/site/href';
</script>

<!-- The site's footer: what whsp promises, then the legal pages and the source. -->
<footer class="mx-auto grid w-full max-w-5xl gap-2 px-4 py-4 text-center text-xs text-fg-muted">
	<p>{m.site_footer_promise()}</p>
	<nav aria-label={m.site_footer_nav_label()} class="flex flex-wrap justify-center gap-x-4">
		<a class="inline-block py-1 link-quiet" href={siteHref('/privacy')}>{m.site_footer_privacy()}</a>
		<a class="inline-block py-1 link-quiet" href={siteHref('/terms')}>{m.site_footer_terms()}</a>
		<a class="inline-block py-1 link-quiet" href={siteHref('/delete-account')}>{m.site_footer_delete_account()}</a>
		<RepoLink class="inline-block py-1">{m.site_footer_source()}</RepoLink>
	</nav>
</footer>
