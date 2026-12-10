<script lang="ts">
	import LanguageSwitcher from '$lib/components/app/LanguageSwitcher.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { resolve } from '$app/paths';
	import { m } from '$lib/paraglide/messages';
	import { siteHref } from '$lib/site/href';

	// [app]: the web app's footer, which leads back to the website first. [languages]: false on a page that has its own language
	// switcher (the app's account page), so there is one per page.
	let { app = false, languages = true }: { app?: boolean; languages?: boolean } = $props();
</script>

<!-- The footer of the site and the app: what whsp promises, then the legal pages, the source, and the language switcher. -->
<footer class="mx-auto grid w-full max-w-5xl gap-2 px-4 py-4 text-center text-xs text-fg-muted">
	<p>{m.site_footer_promise_sealed()}</p>
	<div class="flex flex-wrap items-center justify-center gap-x-6 gap-y-2">
		<nav
			aria-label={app ? m.app_footer_nav_label() : m.site_footer_nav_label()}
			class="flex flex-wrap justify-center gap-x-4"
		>
			{#if app}
				<a class="inline-block py-1 link-quiet" href={siteHref('/')}>{m.app_footer_site()}</a>
				<a class="inline-block py-1 link-quiet" href={resolve('/app/changes')}>{m.app_footer_changes()}</a>
			{/if}
			<a class="inline-block py-1 link-quiet" href={siteHref('/docs')}>{m.site_footer_docs()}</a>
			<a class="inline-block py-1 link-quiet" href={siteHref('/privacy')}>{m.site_footer_privacy()}</a>
			<a class="inline-block py-1 link-quiet" href={siteHref('/terms')}>{m.site_footer_terms()}</a>
			<a class="inline-block py-1 link-quiet" href={siteHref('/delete-account')}>{m.site_footer_delete_account()}</a>
			<RepoLink class="inline-block py-1">{m.site_footer_source()}</RepoLink>
		</nav>
		{#if languages}
			<LanguageSwitcher id="footer-language" />
		{/if}
	</div>
</footer>
