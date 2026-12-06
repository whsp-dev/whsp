<script lang="ts">
	import { page } from '$app/state';
	import { m } from '$lib/paraglide/messages';
	import { getLocale } from '$lib/paraglide/runtime';
	import { siteUrl } from '$lib/site/pages';

	// The head of a page of the site: its title and description, and for a page search engines may index (src/lib/site/pages.ts)
	// the canonical URL and the Open Graph and Twitter card tags link previews are made from, all under WHSP_SITE_ORIGIN. A page
	// kept out of the index says `noindex` instead. The app's pages set their own titles; its layout says `noindex` for them all.
	type Props =
		{ title: string; description: string; indexed?: true } | { title: string; description?: string; indexed: false };
	let { title, description, indexed = true }: Props = $props();

	// The route rather than the address, so `/privacy.html` and `/privacy` name the same page.
	const url = $derived(siteUrl(page.route.id ?? page.url.pathname));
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
		<meta property="og:type" content="website" />
		<meta property="og:site_name" content={m.head_site_name()} />
		<meta property="og:locale" content={getLocale().replace('-', '_')} />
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
