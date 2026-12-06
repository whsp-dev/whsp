import { m } from '../../src/lib/paraglide/messages';
import { APP_URL } from '../ports';
import { expect, signUp, test, unlock } from './fixtures';

test('the app sets html lang without auto-writing whsp.locale and the account page switches language', async ({
	page
}) => {
	await page.goto('/app/sign-in');
	await expect(page.locator('html')).toHaveAttribute('lang', 'en-GB');
	await expect.poll(() => page.evaluate(() => localStorage.getItem('whsp.locale'))).toBeNull();

	await signUp(page);
	await page
		.getByRole('banner')
		.getByRole('link', { name: new RegExp(`^${m.app_account_link({}, { locale: 'en-GB' })}`) })
		.click();
	await expect(page.getByRole('heading', { level: 1, name: m.account_title({}, { locale: 'en-GB' }) })).toBeVisible();
	await expect(page.locator('html')).toHaveAttribute('lang', 'en-GB');

	const panel = page.getByTestId('language-panel');
	await expect(panel).toBeVisible();
	await expect(
		panel.getByRole('heading', { level: 2, name: m.account_language_heading({}, { locale: 'en-GB' }) })
	).toBeVisible();
	const select = panel.getByLabel(m.app_language_label({}, { locale: 'en-GB' }));
	await expect(select).toHaveValue('en-GB');
	await expect(select.locator('option[value="de"]')).toHaveText('Deutsch');
	await expect(select.locator('option[value="de"]')).toHaveAttribute('translate', 'no');
	await expect(select.locator('option[value="de"]')).toHaveAttribute('lang', 'de');

	// Switching reloads the app; the vault locks in memory and reopens in the chosen language.
	await Promise.all([page.waitForEvent('load'), select.selectOption('de')]);
	await expect(page.locator('html')).toHaveAttribute('lang', 'de');
	await expect.poll(() => page.evaluate(() => localStorage.getItem('whsp.locale'))).toBe('de');
	await unlock(page, 'inbox', 'de');

	await page
		.getByRole('banner')
		.getByRole('link', { name: new RegExp(`^${m.app_account_link({}, { locale: 'de' })}`) })
		.click();
	await expect(page.getByRole('heading', { level: 1, name: m.account_title({}, { locale: 'de' }) })).toBeVisible();
	const germanPanel = page.getByTestId('language-panel');
	await expect(
		germanPanel.getByRole('heading', { level: 2, name: m.account_language_heading({}, { locale: 'de' }) })
	).toBeVisible();
	const germanSelect = germanPanel.getByLabel(m.app_language_label({}, { locale: 'de' }));
	await expect(germanSelect).toHaveValue('de');

	// Focus and switch back via keyboard interaction.
	await germanSelect.focus();
	await expect(germanSelect).toBeFocused();
	await Promise.all([page.waitForEvent('load'), germanSelect.selectOption('en-GB')]);
	await expect(page.locator('html')).toHaveAttribute('lang', 'en-GB');
	await expect.poll(() => page.evaluate(() => localStorage.getItem('whsp.locale'))).toBe('en-GB');
	await unlock(page, 'inbox', 'en-GB');
});

test('the app negotiates german from browser languages without writing whsp.locale', async ({ browser }) => {
	const context = await browser.newContext({ locale: 'de-AT', baseURL: APP_URL });
	try {
		const page = await context.newPage();
		await page.goto('/app/sign-in');
		await expect(page.locator('html')).toHaveAttribute('lang', 'de');
		await expect(page.getByRole('heading', { level: 1, name: m.signin_heading({}, { locale: 'de' }) })).toBeVisible();
		await expect.poll(() => page.evaluate(() => localStorage.getItem('whsp.locale'))).toBeNull();
	} finally {
		await context.close();
	}
});
