import { SITE_ORIGIN, sitemapXml } from '$lib/site/pages';

// Written to build/sitemap.xml at build time, under WHSP_SITE_ORIGIN.
export const prerender = true;

export function GET(): Response {
	return new Response(sitemapXml(SITE_ORIGIN), { headers: { 'content-type': 'application/xml' } });
}
