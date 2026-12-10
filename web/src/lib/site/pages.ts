import { locales, localizeHref, type Locale } from '$lib/paraglide/runtime';

// What search engines are told about the site: the pages they may index, listed in sitemap.xml, and what robots.txt keeps them
// out of. The app under /app runs in the browser with a person's keys and has nothing to index; /human-check is the phone app's
// sign-up step; /v1 is the API. `pages.test.ts` fails when a page of the site is in neither list.

/** The public site's origin, from WHSP_SITE_ORIGIN at build time (README.md, "Web App"). */
export const SITE_ORIGIN: string = __WHSP_SITE_ORIGIN__;

/** The pages search engines may index, as their routes. */
export const INDEXED_PAGES = [
	'/',
	'/docs',
	'/docs/cli',
	'/docs/self-hosting',
	'/docs/security',
	'/privacy',
	'/terms',
	'/delete-account',
	'/update'
] as const;

/** Site pages outside `/app` that carry `noindex`: reachable and kept out of `robots.txt` and `sitemap.xml`. */
export const UNINDEXED_PAGES = ['/human-check'] as const;

/** A page's absolute URL on the public site. */
export function siteUrl(path: string, origin: string = SITE_ORIGIN): string {
	return new URL(path, origin).href;
}

/** Locales other than [active] from [available], for `og:locale:alternate` tags. */
export function alternateLocales(active: string, available: readonly string[] = locales): string[] {
	return available.filter((locale) => locale !== active);
}

/** Every indexed site path across [siteLocales], localised through Paraglide's URL patterns. */
export function sitemapPaths(siteLocales: readonly Locale[] = locales): string[] {
	return INDEXED_PAGES.flatMap((path) => siteLocales.map((locale) => localizeHref(path, { locale })));
}

/** Every indexed site path across arbitrary [siteLocales], leaving [base] unprefixed. */
export function localizedSitePaths(siteLocales: readonly string[], base: string): string[] {
	return INDEXED_PAGES.flatMap((path) =>
		siteLocales.map((locale) => (locale === base ? path : path === '/' ? `/${locale}` : `/${locale}${path}`))
	);
}

/** sitemap.xml: every indexed page under `origin` across all locales. No `lastmod`, `changefreq` or `priority`: search engines ignore guesses. */
export function sitemapXml(origin: string, paths: readonly string[] = sitemapPaths()): string {
	const urls = paths.map((path) => `\t<url><loc>${siteUrl(path, origin)}</loc></url>`);
	return [
		'<?xml version="1.0" encoding="UTF-8"?>',
		'<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">',
		...urls,
		'</urlset>',
		''
	].join('\n');
}

/**
 * robots.txt: crawl the site, not the app, the human check or the API, and find the pages in the sitemap. Rules match by prefix,
 * so `/app` alone would also keep crawlers from `/apple-touch-icon.png`: the app is `/app$` (the page itself) and `/app/`.
 */
export function robotsTxt(origin: string): string {
	return [
		'User-agent: *',
		'Disallow: /app$',
		'Disallow: /app/',
		...UNINDEXED_PAGES.map((path) => `Disallow: ${path}`),
		'Disallow: /v1/',
		'',
		`Sitemap: ${siteUrl('/sitemap.xml', origin)}`,
		''
	].join('\n');
}
