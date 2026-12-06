import { expect, test, type Locator, type Page } from '@playwright/test';

async function tabTo(page: Page, target: Locator, limit = 60) {
	for (let i = 0; i < limit; i++) {
		if (await target.evaluate((element) => element === document.activeElement)) return;
		await page.keyboard.press('Tab');
	}
	await expect(target).toBeFocused();
}

test('the site footer has the language switcher with untranslated native names', async ({ page }) => {
	await page.goto('/');
	const footer = page.getByRole('contentinfo');
	const select = footer.getByLabel('Language');
	await expect(select).toBeVisible();
	await expect(select).toHaveValue('en-GB');

	const option = select.locator('option[value="en-GB"]');
	await expect(option).toHaveText('English');
	await expect(option).toHaveAttribute('translate', 'no');
	await expect(option).toHaveAttribute('lang', 'en-GB');

	await page.goto('/privacy');
	await expect(page.getByRole('contentinfo').getByLabel('Language')).toHaveValue('en-GB');
	await expect(page.getByTestId('legal-english-only')).toHaveCount(0);
});

test('the site footer language switcher is reachable by keyboard and stores the choice', async ({
	page,
	browserName
}) => {
	test.skip(
		browserName === 'webkit',
		'Safari on a Mac does not Tab to form controls unless full keyboard access is on'
	);
	await page.goto('/privacy');
	const select = page.getByRole('contentinfo').getByLabel('Language');
	await tabTo(page, select);
	await select.selectOption('en-GB');
	await expect.poll(() => page.evaluate(() => localStorage.getItem('whsp.locale'))).toBe('en-GB');
});

test('human check sets html lang in the browser', async ({ page }) => {
	await page.goto('/human-check');
	await expect(page.locator('html')).toHaveAttribute('lang', 'en-GB');
});
