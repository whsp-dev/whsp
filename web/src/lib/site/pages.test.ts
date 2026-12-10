import { readdirSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import {
	INDEXED_PAGES,
	alternateLocales,
	localizedSitePaths,
	robotsTxt,
	sitemapPaths,
	sitemapXml,
	siteUrl,
	UNINDEXED_PAGES
} from './pages';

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
		expect(locs).toEqual(sitemapPaths().map((path) => siteUrl(path, ORIGIN)));
	});

	it('lists every locale without a trailing slash on non-base roots', () => {
		const paths = localizedSitePaths(['en-GB', 'de', 'pt-BR'], 'en-GB');
		expect(paths).toEqual([
			'/',
			'/de',
			'/pt-BR',
			'/docs',
			'/de/docs',
			'/pt-BR/docs',
			'/docs/cli',
			'/de/docs/cli',
			'/pt-BR/docs/cli',
			'/docs/self-hosting',
			'/de/docs/self-hosting',
			'/pt-BR/docs/self-hosting',
			'/docs/security',
			'/de/docs/security',
			'/pt-BR/docs/security',
			'/privacy',
			'/de/privacy',
			'/pt-BR/privacy',
			'/terms',
			'/de/terms',
			'/pt-BR/terms',
			'/delete-account',
			'/de/delete-account',
			'/pt-BR/delete-account',
			'/update',
			'/de/update',
			'/pt-BR/update'
		]);
		const locs = [...sitemapXml(ORIGIN, paths).matchAll(/<loc>([^<]+)<\/loc>/g)].map((match) => match[1]);
		expect(locs).toEqual([
			'https://example.com/',
			'https://example.com/de',
			'https://example.com/pt-BR',
			'https://example.com/docs',
			'https://example.com/de/docs',
			'https://example.com/pt-BR/docs',
			'https://example.com/docs/cli',
			'https://example.com/de/docs/cli',
			'https://example.com/pt-BR/docs/cli',
			'https://example.com/docs/self-hosting',
			'https://example.com/de/docs/self-hosting',
			'https://example.com/pt-BR/docs/self-hosting',
			'https://example.com/docs/security',
			'https://example.com/de/docs/security',
			'https://example.com/pt-BR/docs/security',
			'https://example.com/privacy',
			'https://example.com/de/privacy',
			'https://example.com/pt-BR/privacy',
			'https://example.com/terms',
			'https://example.com/de/terms',
			'https://example.com/pt-BR/terms',
			'https://example.com/delete-account',
			'https://example.com/de/delete-account',
			'https://example.com/pt-BR/delete-account',
			'https://example.com/update',
			'https://example.com/de/update',
			'https://example.com/pt-BR/update'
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

	it('lists alternate locales other than the active one', () => {
		expect(alternateLocales('en-GB', ['en-GB'])).toEqual([]);
		expect(alternateLocales('en-GB', ['en-GB', 'de', 'pt-BR'])).toEqual(['de', 'pt-BR']);
		expect(alternateLocales('de', ['en-GB', 'de', 'pt-BR'])).toEqual(['en-GB', 'pt-BR']);
	});

	it('take their urls from the origin', () => {
		expect(siteUrl('/', ORIGIN)).toBe('https://example.com/');
		expect(siteUrl('/terms', 'https://example.com/ignored/path')).toBe('https://example.com/terms');
	});
});
