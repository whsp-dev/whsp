import { expect, signUp, test } from './fixtures';

test('the app sets html lang without auto-writing whsp.locale and the account page switches language', async ({
	page
}) => {
	await page.goto('/app/sign-in');
	await expect(page.locator('html')).toHaveAttribute('lang', 'en-GB');
	await expect.poll(() => page.evaluate(() => localStorage.getItem('whsp.locale'))).toBeNull();

	await signUp(page);
	await page
		.getByRole('banner')
		.getByRole('link', { name: /^Account/ })
		.click();
	await expect(page.getByRole('heading', { level: 1, name: 'Account' })).toBeVisible();
	await expect(page.locator('html')).toHaveAttribute('lang', 'en-GB');

	const panel = page.getByTestId('language-panel');
	await expect(panel).toBeVisible();
	await expect(panel.getByRole('heading', { level: 2, name: 'Display language' })).toBeVisible();
	const select = panel.getByLabel('Language');
	await expect(select).toHaveValue('en-GB');
	await select.selectOption('en-GB');
	await expect.poll(() => page.evaluate(() => localStorage.getItem('whsp.locale'))).toBe('en-GB');
});
