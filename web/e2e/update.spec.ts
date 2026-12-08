import { expect, test } from '@playwright/test';
import { m } from '../src/lib/paraglide/messages';

// The site's /update page (design/force-update.md): where every refusal's "update whsp" leads, with each platform's way to
// update. The CLI's lines are the ones its own refusal names for how it was installed.

test('the update page names every way to update with the commands to copy', async ({ page }) => {
	await page.goto('/update');
	await expect(page.getByRole('heading', { level: 1, name: m.update_title() })).toBeVisible();
	await expect(page.getByRole('link', { name: m.site_store_play() })).toHaveAttribute('href', /play\.google\.com/);
	await expect(page.getByRole('link', { name: m.site_store_appstore() })).toHaveAttribute('href', /apps\.apple\.com/);
	await expect(page.getByRole('link', { name: 'latest release' })).toHaveAttribute('href', /\/releases\/latest$/);
	for (const command of [
		'brew upgrade whsp',
		'sudo apt update && sudo apt install --only-upgrade whsp-cli',
		'sudo dnf upgrade whsp-cli',
		'yay -Syu whsp-cli-bin'
	])
		await expect(page.locator('pre', { hasText: command })).toHaveCount(1);
	await expect(page.getByRole('heading', { level: 2, name: m.update_web_title() })).toBeVisible();
});

test('the update page is in german under its locale', async ({ page }) => {
	await page.goto('/de/update');
	await expect(page.locator('html')).toHaveAttribute('lang', 'de');
	await expect(page.getByRole('heading', { level: 1, name: m.update_title({}, { locale: 'de' }) })).toBeVisible();
	await expect(page.locator('pre', { hasText: 'brew upgrade whsp' })).toHaveCount(1);
});
