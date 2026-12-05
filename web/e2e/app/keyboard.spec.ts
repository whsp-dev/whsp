import type { Locator, Page } from '@playwright/test';
import { collectBundle, expect, PASSWORD, signUp, startCliLogin, test, uniqueEmail } from './fixtures';

// The app from the keyboard alone: Tab to each control, Enter to submit or press, Escape to back out.

test.skip(
	({ browserName }) => browserName === 'webkit',
	'Safari on a Mac does not Tab to buttons unless full keyboard access is on, so Tab can not be what reaches them there'
);

/** Presses Tab until [target] has focus, failing after [limit] presses. */
async function tabTo(page: Page, target: Locator, limit = 30) {
	for (let i = 0; i < limit; i++) {
		if (await target.evaluate((element) => element === document.activeElement)) return;
		await page.keyboard.press('Tab');
	}
	await expect(target).toBeFocused();
}

test('an account is made and a topic added muted and deleted from the keyboard', async ({ page }) => {
	await page.goto('/app/sign-up');
	await tabTo(page, page.getByLabel('Email'));
	await page.keyboard.type(uniqueEmail());
	await page.keyboard.press('Tab');
	await expect(page.getByLabel('Password', { exact: true })).toBeFocused();
	await page.keyboard.type(PASSWORD);
	await page.keyboard.press('Enter');

	const heading = page.getByRole('heading', { level: 1, name: 'Save your recovery key' });
	await expect(heading).toBeFocused();
	const key = (await page.getByTestId('recovery-key').innerText()).trim();
	await tabTo(page, page.getByRole('button', { name: 'Copy recovery key' }));
	await tabTo(page, page.getByLabel('Type the last 6 characters of the key'));
	await page.keyboard.type(key.slice(-6));
	await page.keyboard.press('Enter');
	await expect(page.getByRole('heading', { level: 1, name: 'Topics' })).toBeVisible();

	const newTopic = page.getByLabel('New topic');
	await tabTo(page, newTopic);
	await page.keyboard.type('alerts');
	await page.keyboard.press('Enter');
	const card = page.getByRole('article', { name: 'alerts' });
	await expect(card).toBeVisible();

	const mute = card.getByRole('button', { name: 'Mute alerts' });
	await tabTo(page, mute);
	await page.keyboard.press('Enter');
	await expect(mute).toHaveAttribute('aria-pressed', 'true');
	await expect(card.getByTestId('muted-label')).toBeVisible();
	await expect(mute).toBeFocused();
	await page.keyboard.press('Space');
	await expect(mute).toHaveAttribute('aria-pressed', 'false');
	await expect(mute).toBeFocused();

	await tabTo(page, card.getByRole('button', { name: 'Rename alerts' }));
	await page.keyboard.press('Enter');
	await expect(page.getByLabel('New name for alerts')).toBeFocused();
	await page.keyboard.press('Escape');
	await expect(card.getByRole('button', { name: 'Rename alerts' })).toBeFocused();

	await tabTo(page, card.getByRole('button', { name: 'Reveal secret key' }));
	await page.keyboard.press('Enter');
	await expect(card.getByTestId('secret-key')).toBeVisible();

	await tabTo(page, card.getByRole('button', { name: 'Delete alerts' }));
	await page.keyboard.press('Enter');
	const dialog = page.getByRole('alertdialog');
	await expect(dialog).toBeVisible();
	await tabTo(page, dialog.getByRole('button', { name: 'Delete topic' }), 5);
	await page.keyboard.press('Enter');
	await expect(card).toHaveCount(0);
	await expect(newTopic).toBeFocused();
});

test('the password is shown from the keyboard after the field', async ({ page }) => {
	await page.goto('/app/sign-in');
	await tabTo(page, page.getByLabel('Email'));
	await page.keyboard.press('Tab');
	const password = page.getByLabel('Password', { exact: true });
	await expect(password).toBeFocused();
	await page.keyboard.type(PASSWORD);
	await page.keyboard.press('Tab');
	await expect(page.getByRole('button', { name: 'Show password' })).toBeFocused();
	await page.keyboard.press('Enter');
	await expect(password).toHaveAttribute('type', 'text');
	await expect(page.getByRole('button', { name: 'Hide password' })).toBeFocused();
});

test('focus is visible on the controls', async ({ page }) => {
	await page.goto('/app/sign-in');
	await tabTo(page, page.getByRole('button', { name: 'Sign in' }));
	const ring = await page
		.getByRole('button', { name: 'Sign in' })
		.evaluate((element) => getComputedStyle(element).boxShadow);
	expect(ring).not.toBe('none');
});

test('a cli sign in is unlocked and approved from the keyboard', async ({ page, request }) => {
	const { email } = await signUp(page);
	const login = await startCliLogin(request);
	await page.goto(login.link);
	const password = page.getByLabel('Password', { exact: true });
	await tabTo(page, password);
	await page.keyboard.type(PASSWORD);
	await page.keyboard.press('Enter');

	const approve = page.getByRole('button', { name: 'Approve sign-in' });
	await expect(approve).toBeVisible();
	await tabTo(page, approve);
	await page.keyboard.press('Enter');
	await expect(page.getByRole('heading', { level: 1, name: 'Sign-in approved' })).toBeFocused();
	expect((await collectBundle(request, login))?.email).toBe(email);
});
