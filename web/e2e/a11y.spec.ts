import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';

/** Runs axe on what the page shows now, against WCAG 2.2 A and AA, and lists each violation with where it is. */
async function axe(page: Page) {
	const results = await new AxeBuilder({ page })
		.withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
		.analyze();
	return results.violations.map((v) => `${v.id}: ${v.help} (${v.nodes.map((n) => n.target.join(' ')).join(', ')})`);
}

/** The landing page with its demo run through once (instantly, with reduced motion), so axe sees the envelope and the notification. */
async function landing(page: Page, theme: 'Dark' | 'Light') {
	await page.emulateMedia({ reducedMotion: 'reduce' });
	await page.goto('/');
	await page.getByRole('radio', { name: theme }).check();
	await expect(page.locator('html')).toHaveAttribute('data-theme', theme.toLowerCase());
	// Colours ease into the new theme; axe measures them once they have settled.
	await page.waitForFunction(() => document.getAnimations().length === 0);
	await expect(page.getByTestId('device-notes').getByText('backup finished')).toBeVisible();
}

for (const theme of ['Dark', 'Light'] as const) {
	test(`the landing page has no axe violations in the ${theme.toLowerCase()} theme`, async ({ page }) => {
		await landing(page, theme);
		expect(await axe(page)).toEqual([]);
	});

	test(`every get started tab has no axe violations in the ${theme.toLowerCase()} theme`, async ({ page }) => {
		await landing(page, theme);
		for (const name of ['macOS', 'Linux', 'Windows', 'Mobile']) {
			await page.getByRole('tab', { name }).click();
			await expect(page.getByRole('tabpanel', { name })).toBeVisible();
			await page.waitForFunction(() => document.getAnimations().length === 0);
			expect(await axe(page), name).toEqual([]);
		}
	});
}

for (const path of ['/', '/privacy', '/terms', '/delete-account', '/human-check']) {
	test(`${path} has one main landmark and one h1`, async ({ page }) => {
		await page.goto(path);
		await expect(page.getByRole('main')).toHaveCount(1);
		await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
	});
}

for (const theme of ['Dark', 'Light'] as const) {
	for (const [name, path] of [
		['privacy policy', '/privacy'],
		['terms of service', '/terms'],
		['delete account page', '/delete-account']
	] as const) {
		test(`the ${name} has no axe violations in the ${theme.toLowerCase()} theme`, async ({ page }) => {
			await page.goto(path);
			await page.getByRole('radio', { name: theme }).check();
			await expect(page.locator('html')).toHaveAttribute('data-theme', theme.toLowerCase());
			await page.waitForFunction(() => document.getAnimations().length === 0);
			expect(await axe(page)).toEqual([]);
		});
	}
}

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
