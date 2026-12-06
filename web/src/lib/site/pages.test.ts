import { readdirSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { INDEXED_PAGES, robotsTxt, sitemapXml, siteUrl, UNINDEXED_PAGES } from './pages';

const ORIGIN = 'https://example.com';
const ROUTES = join(import.meta.dirname, '..', '..', 'routes');

/** Every page route under src/routes, as its path. */
function pageRoutes(): string[] {
	return readdirSync(ROUTES, { recursive: true, encoding: 'utf8' })
		.filter((file) => file === '+page.svelte' || file.endsWith('/+page.svelte'))
		.map((file) => '/' + file.replace(/\/?\+page\.svelte$/, ''));
}

/** Whether robots.txt keeps a crawler from `path`, the way Google reads it: prefix rules, `$` anchoring the end. */
function blocked(robots: string, path: string): boolean {
	return robots
		.split('\n')
		.filter((line) => line.startsWith('Disallow: '))
		.map((line) => line.slice('Disallow: '.length))
		.some((rule) => (rule.endsWith('$') ? path === rule.slice(0, -1) : path.startsWith(rule)));
}

describe('sitemapXml', () => {
	it('lists exactly the indexed pages under the origin', () => {
		const locs = [...sitemapXml(ORIGIN).matchAll(/<loc>([^<]+)<\/loc>/g)].map((match) => match[1]);
		expect(locs).toEqual([
			'https://example.com/',
			'https://example.com/privacy',
			'https://example.com/terms',
			'https://example.com/delete-account'
		]);
	});

	it('is a sitemaps.org url set', () => {
		const xml = sitemapXml(ORIGIN);
		expect(xml.startsWith('<?xml version="1.0" encoding="UTF-8"?>\n')).toBe(true);
		expect(xml).toContain('<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">');
	});
});

describe('robotsTxt', () => {
	const robots = robotsTxt(ORIGIN);

	it('keeps crawlers out of the app the human check and the api', () => {
		for (const path of ['/app', '/app/', '/app/sign-in', '/app/topics', '/human-check', '/v1/config']) {
			expect(blocked(robots, path), path).toBe(true);
		}
	});

	it('lets crawlers read the site its icons and its scripts', () => {
		for (const path of [...INDEXED_PAGES, '/apple-touch-icon.png', '/favicon.svg', '/_app/immutable/entry/start.js']) {
			expect(blocked(robots, path), path).toBe(false);
		}
	});

	it('points at the sitemap under the origin', () => {
		expect(robots).toContain('\nSitemap: https://example.com/sitemap.xml\n');
	});
});

describe('the pages', () => {
	it('are each indexed or kept out of the index', () => {
		const site = pageRoutes()
			.filter((path) => path !== '/app' && !path.startsWith('/app/'))
			.sort();
		expect(site).toEqual([...INDEXED_PAGES, ...UNINDEXED_PAGES].sort());
	});

	it('take their urls from the origin', () => {
		expect(siteUrl('/', ORIGIN)).toBe('https://example.com/');
		expect(siteUrl('/terms', 'https://example.com/ignored/path')).toBe('https://example.com/terms');
	});
});
