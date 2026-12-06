<script lang="ts">
	import { page } from '$app/state';
	import { m } from '$lib/paraglide/messages';
	import { baseLocale, deLocalizeHref, getLocale, locales, localizeHref } from '$lib/paraglide/runtime';
	import { siteUrl, alternateLocales } from '$lib/site/pages';

	// The head of a page of the site: its title and description, and for a page search engines may index (src/lib/site/pages.ts)
	// the canonical URL, alternate locale links, and the Open Graph and Twitter card tags link previews are made from, all under
	// WHSP_SITE_ORIGIN. A page kept out of the index says `noindex` instead. The app's pages set their own titles; its layout
	// says `noindex` for them all.
	type Props =
		{ title: string; description: string; indexed?: true } | { title: string; description?: string; indexed: false };
	let { title, description, indexed = true }: Props = $props();

	const locale = $derived(getLocale());
	// The route rather than the address, so `/privacy.html` and `/privacy` name the same page.
	const routePath = $derived(page.route.id ?? deLocalizeHref(page.url.pathname));
	const canonicalPath = $derived(localizeHref(routePath, { locale }));
	const url = $derived(siteUrl(canonicalPath));
	// The touch icon, the logo on 180 px square: a summary card takes 144 px and up.
	const image = siteUrl('/apple-touch-icon.png');
</script>

<svelte:head>
	<title>{title}</title>
	{#if description !== undefined}
		<meta name="description" content={description} />
	{/if}
	{#if indexed}
		<link rel="canonical" href={url} />
		{#each locales as loc (loc)}
			<link rel="alternate" hreflang={loc} href={siteUrl(localizeHref(routePath, { locale: loc }))} />
		{/each}
		<link rel="alternate" hreflang="x-default" href={siteUrl(localizeHref(routePath, { locale: baseLocale }))} />
		<meta property="og:type" content="website" />
		<meta property="og:site_name" content={m.head_site_name()} />
		<meta property="og:locale" content={locale.replaceAll('-', '_')} />
		{#each alternateLocales(locale) as alt (alt)}
			<meta property="og:locale:alternate" content={alt.replaceAll('-', '_')} />
		{/each}
		<meta property="og:url" content={url} />
		<meta property="og:title" content={title} />
		<meta property="og:description" content={description} />
		<meta property="og:image" content={image} />
		<meta property="og:image:width" content="180" />
		<meta property="og:image:height" content="180" />
		<meta property="og:image:alt" content={m.head_image_alt()} />
		<meta name="twitter:card" content="summary" />
	{:else}
		<meta name="robots" content="noindex" />
	{/if}
</svelte:head>
