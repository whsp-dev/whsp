import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';

/** Runs axe on what the page shows now, against WCAG 2.2 A and AA, and lists each violation with where it is. */
async function axe(page: Page) {
	const results = await new AxeBuilder({ page })
		.withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
		.analyze();
	return results.violations.map((v) => `${v.id}: ${v.help} (${v.nodes.map((n) => n.target.join(' ')).join(', ')})`);
}

test('the placeholder page has no axe violations in the dark theme', async ({ page }) => {
	await page.goto('/');
	expect(await axe(page)).toEqual([]);
});

test('the placeholder page has no axe violations in the light theme', async ({ page }) => {
	await page.goto('/');
	await page.getByRole('button', { name: 'Switch to the light theme' }).click();
	await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
	expect(await axe(page)).toEqual([]);
});

test('the page has one main landmark and one h1', async ({ page }) => {
	await page.goto('/');
	await expect(page.getByRole('main')).toHaveCount(1);
	await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
});

test('the theme toggle works from the keyboard', async ({ page, browserName }) => {
	test.skip(
		browserName === 'webkit',
		'Safari on a Mac does not Tab to buttons unless full keyboard access is on, so Tab can not be what reaches them there'
	);
	await page.goto('/');
	await page.keyboard.press('Tab');
	const toggle = page.getByRole('button', { name: 'Switch to the light theme' });
	await expect(toggle).toBeFocused();
	await page.keyboard.press('Enter');
	await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
	await expect(page.getByRole('button', { name: 'Switch to the dark theme' })).toBeFocused();
});
