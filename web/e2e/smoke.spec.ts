import { expect, test, type Page } from '@playwright/test';

test('the landing page loads with its title and heading', async ({ page }) => {
	const errors: string[] = [];
	page.on('pageerror', (error) => errors.push(error.message));
	page.on('console', (message) => {
		if (message.type() === 'error') errors.push(message.text());
	});
	await page.goto('/');
	await expect(page).toHaveTitle(/^whsp/);
	await expect(
		page.getByRole('heading', { level: 1, name: 'Push notifications the server can’t read.' })
	).toBeVisible();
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

test('corners are square and borders are hairlines', async ({ page }) => {
	await page.goto('/');
	const themes = page.getByRole('radiogroup', { name: 'Theme' });
	await expect(themes).toHaveCSS('border-radius', '0px');
	const relay = page.getByTestId('relay');
	await expect(relay).toHaveCSS('border-radius', '0px');
	await expect(relay).toHaveCSS('border-left-width', '1px');
	await expect(page.getByRole('link', { name: 'Open the web app' })).toHaveCSS('border-radius', '0px');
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

/** Each block cursor on the page, in em of its own text: its width, how far it rises above the baseline and drops below it. */
async function cursors(page: Page) {
	return page.locator('span.bg-phosphor[aria-hidden="true"]').evaluateAll((elements) =>
		elements.map((cursor) => {
			const box = cursor.getBoundingClientRect();
			const size = parseFloat(getComputedStyle(cursor).fontSize);
			const probe = document.createElement('span');
			probe.style.cssText = 'display:inline-block;width:0;height:0;vertical-align:baseline';
			cursor.after(probe);
			const baseline = probe.getBoundingClientRect().bottom;
			probe.remove();
			return [box.width / size, (baseline - box.top) / size, (box.bottom - baseline) / size];
		})
	);
}

test('the landing and the app use one block cursor at every size', async ({ page }) => {
	// Half an em wide, from 0.8em above the baseline to 0.1em below it, give or take a rounded pixel.
	const shape = [0.5, 0.8, 0.1];
	const expectShape = (measured: number[][], count: number) => {
		expect(measured).toHaveLength(count);
		for (const cursor of measured) cursor.forEach((value, i) => expect(value).toBeCloseTo(shape[i] ?? 0, 1));
	};
	await page.emulateMedia({ reducedMotion: 'reduce' });
	await page.goto('/');
	await expect(page.getByTestId('device-notes').getByText('backup finished')).toBeVisible();
	// The headline's and the idle terminal prompt's.
	expectShape(await cursors(page), 2);

	await page.goto('/app/sign-in');
	await expect(page.getByRole('heading', { level: 1, name: 'Sign in' })).toBeVisible();
	expectShape(await cursors(page), 1);
});
