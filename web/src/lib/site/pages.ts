// What search engines are told about the site: the pages they may index, listed in sitemap.xml, and what robots.txt keeps them
// out of. The app under /app runs in the browser with a person's keys and has nothing to index; /human-check is the phone app's
// sign-up step; /v1 is the API. `pages.test.ts` fails when a page of the site is in neither list.

/** The public site's origin, from WHSP_SITE_ORIGIN at build time (README.md, "Web App"). */
export const SITE_ORIGIN: string = __WHSP_SITE_ORIGIN__;

/** The pages search engines may index, as their routes. */
export const INDEXED_PAGES = ['/', '/privacy', '/terms', '/delete-account'] as const;

/** The pages that are prerendered but carry `noindex`: reachable, never listed. */
export const UNINDEXED_PAGES = ['/human-check'] as const;

/** A page's absolute URL on the public site. */
export function siteUrl(path: string, origin: string = SITE_ORIGIN): string {
	return new URL(path, origin).href;
}

/** sitemap.xml: every indexed page under `origin`. No `lastmod`, `changefreq` or `priority`: search engines ignore guesses. */
export function sitemapXml(origin: string): string {
	const urls = INDEXED_PAGES.map((path) => `\t<url><loc>${siteUrl(path, origin)}</loc></url>`);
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
