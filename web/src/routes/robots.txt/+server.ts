import { robotsTxt, SITE_ORIGIN } from '$lib/site/pages';

// Written to build/robots.txt at build time, under WHSP_SITE_ORIGIN.
export const prerender = true;

export function GET(): Response {
	return new Response(robotsTxt(SITE_ORIGIN), { headers: { 'content-type': 'text/plain' } });
}
