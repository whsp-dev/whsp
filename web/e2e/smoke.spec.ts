import { expect, test } from '@playwright/test';

test('the placeholder page loads with its title and heading', async ({ page }) => {
	const errors: string[] = [];
	page.on('pageerror', (error) => errors.push(error.message));
	page.on('console', (message) => {
		if (message.type() === 'error') errors.push(message.text());
	});
	await page.goto('/');
	await expect(page).toHaveTitle('whsp');
	await expect(page.getByRole('heading', { level: 1, name: 'whsp' })).toBeVisible();
	expect(errors).toEqual([]);
});

test('the page follows the system theme until a theme is picked', async ({ page }) => {
	const html = page.locator('html');
	await page.emulateMedia({ colorScheme: 'dark' });
	await page.goto('/');
	await expect(html).toHaveAttribute('data-theme', 'dark');
	await expect(page.locator('body')).toHaveCSS('background-color', 'rgb(3, 6, 4)');
	await expect(page.getByRole('radio', { name: 'System' })).toBeChecked();

	await page.emulateMedia({ colorScheme: 'light' });
	await expect(html).toHaveAttribute('data-theme', 'light');
	await expect(page.locator('body')).toHaveCSS('background-color', 'rgb(243, 246, 243)');

	await page.getByRole('radio', { name: 'Dark' }).check();
	await expect(html).toHaveAttribute('data-theme', 'dark');
	await page.reload();
	await expect(html).toHaveAttribute('data-theme', 'dark');
	await expect(page.getByRole('radio', { name: 'Dark' })).toBeChecked();

	await page.getByRole('radio', { name: 'System' }).check();
	await expect(html).toHaveAttribute('data-theme', 'light');
});

test('the page content and footer are centred', async ({ page }) => {
	await page.goto('/');
	const width = page.viewportSize()?.width ?? 0;
	for (const target of [page.getByRole('heading', { level: 1 }), page.getByRole('region', { name: 'Sample' })]) {
		const box = await target.boundingBox();
		expect(Math.abs((box?.x ?? 0) + (box?.width ?? 0) / 2 - width / 2)).toBeLessThanOrEqual(1);
	}
	for (const target of [page.getByRole('main'), page.getByRole('contentinfo')]) {
		expect(await target.evaluate((element) => getComputedStyle(element).textAlign)).toBe('center');
	}
});

test('corners are square and borders are hairlines', async ({ page }) => {
	await page.goto('/');
	const themes = page.getByRole('radiogroup', { name: 'Theme' });
	await expect(themes).toHaveCSS('border-radius', '0px');
	const sample = page.getByRole('region', { name: 'Sample' });
	await expect(sample).toHaveCSS('border-radius', '0px');
	await expect(sample).toHaveCSS('border-left-width', '1px');
});

test('the fonts come from the site and not a font cdn', async ({ page }) => {
	const fonts: string[] = [];
	page.on('request', (request) => {
		if (request.resourceType() === 'font') fonts.push(request.url());
	});
	await page.goto('/');
	await page.evaluate(() => document.fonts.ready);
	expect(fonts.length).toBeGreaterThan(0);
	const origin = new URL(page.url()).origin;
	expect(fonts.filter((url) => !url.startsWith(origin))).toEqual([]);
	expect(await page.evaluate(() => document.fonts.check('16px "JetBrains Mono Variable"'))).toBe(true);
});

test('a page path the site does not have gets the 200 html fallback that boots the app', async ({ page }) => {
	const response = await page.goto('/app');
	expect(response?.status()).toBe(200);
	expect(await response?.text()).toContain('/_app/immutable/');
});
