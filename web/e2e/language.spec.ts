import { expect, test, type Locator, type Page } from '@playwright/test';
import { m } from '../src/lib/paraglide/messages';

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

	const optionEn = select.locator('option[value="en-GB"]');
	await expect(optionEn).toHaveText('English');
	await expect(optionEn).toHaveAttribute('translate', 'no');
	await expect(optionEn).toHaveAttribute('lang', 'en-GB');

	const optionDe = select.locator('option[value="de"]');
	await expect(optionDe).toHaveText('Deutsch');
	await expect(optionDe).toHaveAttribute('translate', 'no');
	await expect(optionDe).toHaveAttribute('lang', 'de');

	await page.goto('/privacy');
	await expect(page.getByRole('contentinfo').getByLabel('Language')).toHaveValue('en-GB');
	await expect(page.getByTestId('legal-english-only')).toHaveCount(0);
});

test('the site footer language switcher moves between english and german urls and persists into the app', async ({
	page
}) => {
	await page.goto('/');
	await page
		.getByRole('contentinfo')
		.getByLabel(m.app_language_label({}, { locale: 'en-GB' }))
		.selectOption('de');
	await expect(page).toHaveURL(/\/de$/);
	await expect(page.locator('html')).toHaveAttribute('lang', 'de');
	await expect.poll(() => page.evaluate(() => localStorage.getItem('whsp.locale'))).toBe('de');
	await expect(page.getByRole('link', { name: m.site_hero_open_app({}, { locale: 'de' }) })).toBeVisible();

	await page
		.getByRole('contentinfo')
		.getByLabel(m.app_language_label({}, { locale: 'de' }))
		.selectOption('en-GB');
	await expect(page).toHaveURL(/\/$/);
	await expect(page.locator('html')).toHaveAttribute('lang', 'en-GB');
	await expect.poll(() => page.evaluate(() => localStorage.getItem('whsp.locale'))).toBe('en-GB');
	await expect(page.getByRole('link', { name: m.site_hero_open_app({}, { locale: 'en-GB' }) })).toBeVisible();

	await page.goto('/de/privacy');
	await expect(page.locator('html')).toHaveAttribute('lang', 'de');
	await expect(page.getByTestId('legal-english-only')).toHaveText(m.legal_english_only({}, { locale: 'de' }));
	await expect(page.locator('main .legal')).toHaveAttribute('lang', 'en-GB');
	await page
		.getByRole('contentinfo')
		.getByLabel(m.app_language_label({}, { locale: 'de' }))
		.selectOption('en-GB');
	await expect(page).toHaveURL(/\/privacy$/);
	await expect(page.locator('html')).toHaveAttribute('lang', 'en-GB');
	await expect(page.getByTestId('legal-english-only')).toHaveCount(0);

	await page
		.getByRole('contentinfo')
		.getByLabel(m.app_language_label({}, { locale: 'en-GB' }))
		.selectOption('de');
	await expect(page).toHaveURL(/\/de\/privacy$/);
	await page.goto('/app/sign-in');
	await expect(page.locator('html')).toHaveAttribute('lang', 'de');
	await expect(page.getByRole('heading', { level: 1, name: m.signin_heading({}, { locale: 'de' }) })).toBeVisible();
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
	const select = page.getByRole('contentinfo').getByLabel(m.app_language_label({}, { locale: 'en-GB' }));
	await tabTo(page, select);
	await select.selectOption('de');
	await expect(page).toHaveURL(/\/de\/privacy$/);
	await expect.poll(() => page.evaluate(() => localStorage.getItem('whsp.locale'))).toBe('de');
});

test('human check sets html lang in the browser', async ({ page, browser }) => {
	await page.goto('/human-check');
	await expect(page.locator('html')).toHaveAttribute('lang', 'en-GB');

	const german = await browser.newContext({ locale: 'de-DE' });
	try {
		const germanPage = await german.newPage();
		await germanPage.goto('/human-check');
		await expect(germanPage.locator('html')).toHaveAttribute('lang', 'de');
		await expect(germanPage).toHaveTitle(
			m.page_title({ page: m.human_check_title({}, { locale: 'de' }) }, { locale: 'de' })
		);
	} finally {
		await german.close();
	}
});
