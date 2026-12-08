import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { expect, test } from '@playwright/test';

// What search engines and link previews read from the built site: the sitemap, robots.txt and each page's head
// (src/lib/site/pages.ts, PageHead.svelte). The origin is whatever WHSP_SITE_ORIGIN was at build time, so these compare paths.

interface ProjectSettings {
	baseLocale: string;
	locales: string[];
}

const settings = JSON.parse(
	readFileSync(join(import.meta.dirname, '..', 'project.inlang', 'settings.json'), 'utf8')
) as ProjectSettings;

const SITE_ROUTES = ['/', '/privacy', '/terms', '/delete-account', '/update'] as const;

function localizePath(route: string, locale: string): string {
	if (locale === settings.baseLocale) return route;
	return route === '/' ? `/${locale}` : `/${locale}${route}`;
}

const INDEXED = SITE_ROUTES.flatMap((route) =>
	settings.locales.map((locale) => ({ route, locale, path: localizePath(route, locale) }))
);

test('the sitemap lists exactly the public pages', async ({ request }) => {
	const response = await request.get('/sitemap.xml');
	expect(response.ok()).toBe(true);
	expect(response.headers()['content-type']).toBe('application/xml');
	const urls = [...(await response.text()).matchAll(/<loc>([^<]+)<\/loc>/g)].map((match) => new URL(match[1] ?? ''));
	expect(urls.map((url) => url.pathname)).toEqual(INDEXED.map((entry) => entry.path));
	expect(new Set(urls.map((url) => url.origin)).size).toBe(1);
});

test('robots.txt keeps crawlers out of the app and points at the sitemap', async ({ request }) => {
	const response = await request.get('/robots.txt');
	expect(response.ok()).toBe(true);
	const robots = await response.text();
	expect(robots).toContain('Disallow: /app/\n');
	expect(robots).toMatch(/\nSitemap: https?:\/\/[^/\s]+\/sitemap\.xml\n/);
});

test('every public page has its own title description canonical url and preview', async ({ page }) => {
	for (const locale of settings.locales) {
		const titles = new Set<string>();
		const descriptions = new Set<string>();
		for (const route of SITE_ROUTES) {
			const path = localizePath(route, locale);
			await page.goto(path);
			await expect(page.locator('html'), path).toHaveAttribute('lang', locale);

			const head = page.locator('head');
			const meta = (selector: string) => head.locator(selector).getAttribute('content');

			const title = await page.title();
			const description = (await meta('meta[name="description"]')) ?? '';
			expect(description, path).not.toBe('');
			titles.add(title);
			descriptions.add(description);

			const canonical = (await head.locator('link[rel="canonical"]').getAttribute('href')) ?? '';
			expect(new URL(canonical).pathname, path).toBe(path);
			expect(await meta('meta[property="og:url"]'), path).toBe(canonical);
			expect(await meta('meta[property="og:title"]'), path).toBe(title);
			expect(await meta('meta[property="og:description"]'), path).toBe(description);
			expect(await meta('meta[property="og:type"]'), path).toBe('website');
			expect(await meta('meta[property="og:locale"]'), path).toBe(locale.replaceAll('-', '_'));

			const otherLocales = settings.locales.filter((other) => other !== locale);
			await expect(head.locator('meta[property="og:locale:alternate"]'), path).toHaveCount(otherLocales.length);
			for (const other of otherLocales) {
				await expect(
					head.locator(`meta[property="og:locale:alternate"][content="${other.replaceAll('-', '_')}"]`),
					path
				).toHaveCount(1);
			}

			await expect(head.locator('link[rel="alternate"][hreflang]'), path).toHaveCount(settings.locales.length + 1);
			for (const altLocale of settings.locales) {
				const href = await head.locator(`link[rel="alternate"][hreflang="${altLocale}"]`).getAttribute('href');
				expect(new URL(href ?? '').pathname, `${path} hreflang ${altLocale}`).toBe(localizePath(route, altLocale));
			}
			const xDefault = await head.locator('link[rel="alternate"][hreflang="x-default"]').getAttribute('href');
			expect(new URL(xDefault ?? '').pathname, `${path} hreflang x-default`).toBe(
				localizePath(route, settings.baseLocale)
			);

			expect(new URL((await meta('meta[property="og:image"]')) ?? '').pathname, path).toBe('/apple-touch-icon.png');
			expect(await meta('meta[name="twitter:card"]'), path).toBe('summary');
			await expect(head.locator('meta[name="robots"]'), path).toHaveCount(0);
			// One of each, after hydration too.
			await expect(head.locator('link[rel="canonical"]'), path).toHaveCount(1);
			await expect(head.locator('meta[name="description"]'), path).toHaveCount(1);
		}
		expect(titles.size, locale).toBe(SITE_ROUTES.length);
		expect(descriptions.size, locale).toBe(SITE_ROUTES.length);
	}
});

test('the human check is kept out of the index', async ({ page }) => {
	await page.goto('/human-check');
	await expect(page.locator('head meta[name="robots"]')).toHaveAttribute('content', 'noindex');
	await expect(page.locator('head link[rel="canonical"]')).toHaveCount(0);
});
