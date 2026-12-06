import { expect, test } from './fixtures';

// The app against a real whsp-server: none of its pages belongs in a search engine, and the server hands crawlers the site's
// robots.txt and sitemap.xml with their types.

test('the app pages carry noindex', async ({ page }) => {
	for (const path of ['/app/sign-in', '/app/sign-up', '/app/recover']) {
		await page.goto(path);
		await expect(page.getByRole('heading', { level: 1 }), path).toBeVisible();
		await expect(page.locator('head meta[name="robots"]'), path).toHaveAttribute('content', 'noindex');
		await expect(page.locator('head link[rel="canonical"]'), path).toHaveCount(0);
	}
});

test('the server serves robots.txt and the sitemap', async ({ request }) => {
	const robots = await request.get('/robots.txt');
	expect(robots.ok()).toBe(true);
	expect(robots.headers()['content-type']).toMatch(/^text\/plain/);
	expect(await robots.text()).toContain('Disallow: /app/\n');

	const sitemap = await request.get('/sitemap.xml');
	expect(sitemap.ok()).toBe(true);
	expect(sitemap.headers()['content-type']).toMatch(/^application\/xml/);
	expect(await sitemap.text()).toContain('<urlset');
});
