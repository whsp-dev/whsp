import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { m } from '../src/lib/paraglide/messages';
import { baseLocale, type Locale } from '../src/lib/paraglide/runtime';

function localizePath(route: string, locale: Locale): string {
	if (locale === baseLocale) return route;
	return route === '/' ? `/${locale}` : `/${locale}${route}`;
}

/** Runs axe on what the page shows now, against WCAG 2.2 A and AA, and lists each violation with where it is. */
async function axe(page: Page) {
	const results = await new AxeBuilder({ page })
		.withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
		.analyze();
	return results.violations.map((v) => `${v.id}: ${v.help} (${v.nodes.map((n) => n.target.join(' ')).join(', ')})`);
}

/** The landing page with its demo run through once (instantly, with reduced motion), so axe sees the envelope and the notification. */
async function landing(page: Page, theme: 'dark' | 'light', locale: Locale = 'en-GB') {
	await page.emulateMedia({ reducedMotion: 'reduce' });
	await page.goto(localizePath('/', locale));
	const themeLabel = theme === 'dark' ? m.app_theme_dark({}, { locale }) : m.app_theme_light({}, { locale });
	await page.getByRole('radio', { name: themeLabel }).check();
	await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
	// Colours ease into the new theme; axe measures them once they have settled.
	await page.waitForFunction(() => document.getAnimations().length === 0);
	await expect(page.getByTestId('device-notes').getByText(m.site_demo_default_message({}, { locale }))).toBeVisible();
}

for (const locale of ['en-GB', 'de'] as const) {
	for (const theme of ['dark', 'light'] as const) {
		test(`the ${locale} landing page has no axe violations in the ${theme} theme`, async ({ page }) => {
			await landing(page, theme, locale);
			expect(await axe(page)).toEqual([]);
		});

		test(`every ${locale} get started tab has no axe violations in the ${theme} theme`, async ({ page }) => {
			await landing(page, theme, locale);
			const tabs = [
				m.site_start_tab_macos({}, { locale }),
				m.site_start_tab_linux({}, { locale }),
				m.site_start_tab_windows({}, { locale }),
				m.site_start_tab_phone({}, { locale })
			];
			for (const name of tabs) {
				await page.getByRole('tab', { name }).click();
				await expect(page.getByRole('tabpanel', { name })).toBeVisible();
				await page.waitForFunction(() => document.getAnimations().length === 0);
				expect(await axe(page), name).toEqual([]);
			}
		});
	}

	for (const route of [
		'/',
		'/docs',
		'/docs/cli',
		'/docs/self-hosting',
		'/docs/security',
		'/privacy',
		'/terms',
		'/delete-account',
		'/update'
	] as const) {
		const path = localizePath(route, locale);
		test(`${path} has one main landmark and one h1`, async ({ page }) => {
			await page.goto(path);
			await expect(page.getByRole('main')).toHaveCount(1);
			await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
		});
	}

	for (const theme of ['dark', 'light'] as const) {
		for (const [name, route] of [
			['docs', '/docs'],
			['cli docs', '/docs/cli'],
			['self-hosting docs', '/docs/self-hosting'],
			['security docs', '/docs/security'],
			['privacy policy', '/privacy'],
			['terms of service', '/terms'],
			['delete account page', '/delete-account'],
			['update page', '/update']
		] as const) {
			test(`the ${locale} ${name} has no axe violations in the ${theme} theme`, async ({ page }) => {
				await page.goto(localizePath(route, locale));
				const themeLabel = theme === 'dark' ? m.app_theme_dark({}, { locale }) : m.app_theme_light({}, { locale });
				await page.getByRole('radio', { name: themeLabel }).check();
				await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
				await page.waitForFunction(() => document.getAnimations().length === 0);
				expect(await axe(page)).toEqual([]);
			});
		}
	}
}

test('/human-check has one main landmark and one h1', async ({ page }) => {
	await page.goto('/human-check');
	await expect(page.getByRole('main')).toHaveCount(1);
	await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
});

test('the german legal pages show the english-only notice and keep lang en-GB on the document', async ({ page }) => {
	for (const [route, title] of [
		['/privacy', m.legal_privacy_title({}, { locale: 'de' })],
		['/terms', m.legal_terms_title({}, { locale: 'de' })],
		['/delete-account', m.legal_delete_title({}, { locale: 'de' })]
	] as const) {
		await page.goto(localizePath(route, 'de'));
		await expect(page.locator('html')).toHaveAttribute('lang', 'de');
		await expect(page.getByRole('heading', { level: 1, name: title })).toBeVisible();
		await expect(page.getByTestId('legal-english-only')).toHaveText(m.legal_english_only({}, { locale: 'de' }));
		await expect(page.locator('main .prose-text')).toHaveAttribute('lang', 'en-GB');
	}
});

test('the german docs are in german with no english-only notice', async ({ page }) => {
	await page.goto(localizePath('/docs/security', 'de'));
	await expect(page.locator('html')).toHaveAttribute('lang', 'de');
	await expect(
		page.getByRole('heading', { level: 1, name: m.docs_security_title({}, { locale: 'de' }) })
	).toBeVisible();
	await expect(page.getByTestId('docs-english-only')).toHaveCount(0);
	await expect(page.locator('main .prose-text')).not.toHaveAttribute('lang');
	const contents = page.getByRole('navigation', { name: m.docs_nav_label({}, { locale: 'de' }) });
	await contents.getByRole('link', { name: m.docs_cli_title({}, { locale: 'de' }) }).click();
	await expect(page).toHaveURL(/\/de\/docs\/cli$/);
});

test('the docs are reached from the landing and lead from page to page', async ({ page }) => {
	await page.goto('/');
	await page.getByRole('contentinfo').getByRole('link', { name: 'Docs' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Docs' })).toBeVisible();
	await page.getByRole('main').getByRole('link', { name: 'Use the CLI', exact: true }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Use the CLI' })).toBeVisible();
	const contents = page.getByRole('navigation', { name: 'Docs' });
	await expect(contents.getByRole('link', { name: 'Use the CLI' })).toHaveAttribute('aria-current', 'page');
	const pages = page.getByRole('navigation', { name: 'Previous and next page' });
	await pages.getByRole('link', { name: /Run your own server/ }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Run your own server' })).toBeVisible();
	await page
		.getByRole('navigation', { name: 'Previous and next page' })
		.getByRole('link', { name: /How your messages/ })
		.click();
	await expect(page.getByRole('heading', { level: 1, name: 'How your messages stay private' })).toBeVisible();

	await page.goto('/#pricing');
	await page.getByRole('link', { name: 'How to self-host' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Run your own server' })).toBeVisible();
});

test('the german footer links the german legal pages', async ({ page }) => {
	await page.goto('/de');
	const footer = page.getByRole('contentinfo');
	await footer.getByRole('link', { name: m.site_footer_privacy({}, { locale: 'de' }) }).click();
	await expect(page).toHaveURL(/\/de\/privacy$/);
	await expect(
		page.getByRole('heading', { level: 1, name: m.legal_privacy_title({}, { locale: 'de' }) })
	).toBeVisible();

	await page
		.getByRole('contentinfo')
		.getByRole('link', { name: m.site_footer_terms({}, { locale: 'de' }) })
		.click();
	await expect(page).toHaveURL(/\/de\/terms$/);
	await expect(page.getByRole('heading', { level: 1, name: m.legal_terms_title({}, { locale: 'de' }) })).toBeVisible();

	await page
		.getByRole('contentinfo')
		.getByRole('link', { name: m.site_footer_delete_account({}, { locale: 'de' }) })
		.click();
	await expect(page).toHaveURL(/\/de\/delete-account$/);
	await expect(page.getByRole('heading', { level: 1, name: m.legal_delete_title({}, { locale: 'de' }) })).toBeVisible();
});

test('the footer links the legal pages and each one links the other', async ({ page }) => {
	await page.goto('/');
	const footer = page.getByRole('contentinfo');
	await footer.getByRole('link', { name: 'Privacy' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Privacy Policy' })).toBeVisible();
	await page.getByRole('main').getByRole('link', { name: 'Terms of Service' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Terms of Service' })).toBeVisible();
	await page.getByRole('main').getByRole('link', { name: 'Privacy Policy' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Privacy Policy' })).toBeVisible();
});

test('the delete account page leads to the app and is linked from the footer and the privacy policy', async ({
	page
}) => {
	await page.goto('/');
	await page.getByRole('contentinfo').getByRole('link', { name: 'Delete account' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Delete your account' })).toBeVisible();
	const main = page.getByRole('main');
	await expect(main.getByRole('listitem').first().getByRole('link')).toHaveAttribute('href', '/app/account');
	await expect(main.getByRole('link', { name: 'support@whsp.dev' })).toHaveAttribute('href', 'mailto:support@whsp.dev');
	await page.goto('/privacy');
	await main.getByRole('link', { name: 'deleting your account' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Delete your account' })).toBeVisible();
});
