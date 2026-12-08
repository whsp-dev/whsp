import { m } from '../../src/lib/paraglide/messages';
import { expect, openInbox, signUp, test } from './fixtures';

// A tab left open across a deploy (design/force-update.md, Web): SvelteKit's version check sees the new build within 15
// minutes, and the inbox offers a reload. It never reloads by itself, which would lose a half-typed form.

test('a deploy since the tab loaded offers a reload in the inbox and only reloads when asked', async ({ page }) => {
	await page.clock.install();
	await signUp(page);
	await openInbox(page);
	await expect(page.getByTestId('web-updated')).toHaveCount(0);

	await page.route('**/_app/version.json', (route) => route.fulfill({ json: { version: 'a-newer-build' } }));
	await page.clock.fastForward('15:01');
	const notice = page.getByTestId('web-updated');
	await expect(notice).toContainText(m.inbox_web_updated());

	let loads = 0;
	page.on('load', () => loads++);
	await page.clock.fastForward('15:01');
	expect(loads).toBe(0);
	await Promise.all([
		page.waitForEvent('load'),
		notice.getByRole('button', { name: m.inbox_web_updated_reload() }).click()
	]);
	expect(loads).toBe(1);
});
