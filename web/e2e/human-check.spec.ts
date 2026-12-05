import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';

// The page the phone app shows in a WebView for sign-up's human check: it hands Turnstile's events to the app's `whspApp` bridge.
// Turnstile itself is stood in for by a script that passes at once, served where the real one would load from.

const PASSING_TURNSTILE = `
window.turnstile = {
	render(element, options) {
		element.textContent = 'passed (' + options.theme + ')';
		setTimeout(() => options.callback('pass-token'), 0);
		return 'widget';
	},
	reset() {},
	remove() {}
};`;

/** Opens the page with a stand-in bridge that records what the page tells the app. */
async function openWithBridge(page: Page, query: string) {
	await page.route('https://challenges.cloudflare.com/**', (route) =>
		route.fulfill({ contentType: 'text/javascript', body: PASSING_TURNSTILE })
	);
	await page.addInitScript(() => {
		const told: string[] = [];
		Object.assign(window, { told, whspApp: { postMessage: (message: string) => told.push(message) } });
	});
	await page.goto(`/human-check${query}`);
}

test('the human check hands its pass to the app', async ({ page }) => {
	await openWithBridge(page, '?sitekey=1x00000000000000000000AA&theme=light');
	await expect(page.getByText('passed (light)')).toBeVisible();
	await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
	await expect
		.poll(() => page.evaluate(() => (window as unknown as { told: string[] }).told))
		.toEqual([JSON.stringify({ type: 'token', token: 'pass-token' })]);
});

test('the human check without a site key tells the app it failed', async ({ page }) => {
	await openWithBridge(page, '');
	await expect(page.getByText('The human check couldn’t load.')).toBeVisible();
	await expect
		.poll(() => page.evaluate(() => (window as unknown as { told: string[] }).told))
		.toEqual([JSON.stringify({ type: 'error' })]);
});

for (const theme of ['dark', 'light'] as const) {
	test(`the human check has no axe violations in the ${theme} theme`, async ({ page }) => {
		await openWithBridge(page, `?theme=${theme}`);
		await expect(page.getByText('The human check couldn’t load.')).toBeVisible();
		const results = await new AxeBuilder({ page })
			.withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
			.analyze();
		expect(results.violations.map((v) => v.id)).toEqual([]);
	});
}
