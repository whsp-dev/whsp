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

test('the page is dark by default and the toggle switches it to paper light and back', async ({ page }) => {
	await page.goto('/');
	const html = page.locator('html');
	await expect(html).toHaveAttribute('data-theme', 'dark');
	await expect(page.locator('body')).toHaveCSS('background-color', 'rgb(3, 6, 4)');

	await page.getByRole('button', { name: 'Switch to the light theme' }).click();
	await expect(html).toHaveAttribute('data-theme', 'light');
	await expect(page.locator('body')).toHaveCSS('background-color', 'rgb(243, 246, 243)');

	await page.getByRole('button', { name: 'Switch to the dark theme' }).click();
	await expect(html).toHaveAttribute('data-theme', 'dark');
});

test('corners are square and borders are hairlines', async ({ page }) => {
	await page.goto('/');
	const button = page.getByRole('button', { name: 'Switch to the light theme' });
	await expect(button).toHaveCSS('border-radius', '0px');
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
