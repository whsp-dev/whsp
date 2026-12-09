import type { Locator, Page } from '@playwright/test';
import { addTopic, collectBundle, expect, PASSWORD, signUp, startCliLogin, test, uniqueEmail } from './fixtures';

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
	await expect(page.getByRole('heading', { level: 1, name: 'Inbox' })).toBeVisible();
	await tabTo(page, page.getByRole('navigation', { name: 'App' }).getByRole('link', { name: 'Topics' }));
	await page.keyboard.press('Enter');
	await expect(page.getByRole('heading', { level: 1, name: 'Topics' })).toBeVisible();

	const newTopic = page.getByLabel('New topic');
	await tabTo(page, newTopic);
	await page.keyboard.type('alerts');
	await page.keyboard.press('Enter');
	const card = page.getByRole('article', { name: 'alerts' });
	await expect(card).toBeVisible();
	// A second topic, which later takes the deleted one's place and its focus: typed into the field once it's ready again.
	await expect(newTopic).toBeEnabled();
	await newTopic.focus();
	await page.keyboard.type('backups');
	await page.keyboard.press('Enter');
	const backups = page.getByRole('article', { name: 'backups' });
	await expect(backups).toBeVisible();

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

	const remove = card.getByRole('button', { name: 'Delete alerts' });
	await tabTo(page, remove);
	await page.keyboard.press('Enter');
	const dialog = page.getByRole('alertdialog');
	// It takes focus as it opens (pressed sooner, Escape would close it before that and lose the focus).
	await expect(dialog).toBeFocused();
	// Escape keeps it, and focus goes back to Delete.
	await page.keyboard.press('Escape');
	await expect(dialog).toBeHidden();
	await expect(remove).toBeFocused();
	await page.keyboard.press('Enter');
	await expect(dialog).toBeVisible();
	await tabTo(page, dialog.getByRole('button', { name: 'Delete topic' }), 5);
	await page.keyboard.press('Enter');
	await expect(dialog.getByRole('button', { name: 'Delete topic' })).toHaveAttribute('aria-busy', 'true');
	await expect(card).toBeVisible();
	await expect(card).toHaveCount(0);
	await expect(backups).toBeFocused();

	await tabTo(page, backups.getByRole('button', { name: 'Delete backups' }));
	await page.keyboard.press('Enter');
	await tabTo(page, dialog.getByRole('button', { name: 'Delete topic' }), 5);
	await page.keyboard.press('Enter');
	await expect(backups).toHaveCount(0);
	await expect(page.getByRole('heading', { level: 1, name: 'Topics' })).toBeFocused();
});

test('the account is deleted from the keyboard', async ({ page }) => {
	await signUp(page);
	await tabTo(page, page.getByRole('banner').getByRole('link', { name: /^Account/ }));
	await page.keyboard.press('Enter');
	await expect(page.getByRole('heading', { level: 1, name: 'Account' })).toBeVisible();
	await tabTo(page, page.getByLabel('Your password', { exact: true }));
	await page.keyboard.type(PASSWORD);
	const submit = page.getByRole('button', { name: 'Delete account' });
	await tabTo(page, submit, 5);
	await page.keyboard.press('Enter');
	// Busy, it spins in place of its icon and keeps the focus a disabled button would drop (design/LANGUAGE.md, Busy).
	await expect(submit).toHaveAttribute('aria-busy', 'true');
	await expect(submit).toBeFocused();
	await expect(page.getByTestId('account-deleted')).toBeVisible();
});

test('a message is sent from a topic and deleted from the inbox by keyboard', async ({ page }) => {
	await signUp(page);
	await addTopic(page, 'alerts');

	// The terminal lines show first; the arrow keys move to the other way of sending.
	const terminal = page.getByRole('tab', { name: 'Terminal' });
	await expect(terminal).toHaveAttribute('aria-selected', 'true');
	await expect(page.getByLabel('Message', { exact: true })).toBeHidden();
	await tabTo(page, terminal);
	await page.keyboard.press('ArrowRight');
	const browser = page.getByRole('tab', { name: 'Test from here' });
	await expect(browser).toBeFocused();
	await expect(browser).toHaveAttribute('aria-selected', 'true');
	await tabTo(page, page.getByLabel('Title'), 5);
	await page.keyboard.type('Deploy');
	await page.keyboard.press('Tab');
	await expect(page.getByLabel('Message', { exact: true })).toBeFocused();
	await page.keyboard.type('first line');
	await page.keyboard.press('Enter');
	await page.keyboard.type('second line');
	// The priority and lifetime fold open from the keyboard too.
	await page.keyboard.press('Tab');
	const more = page.locator('summary');
	await expect(more).toBeFocused();
	await page.keyboard.press('Enter');
	await page.keyboard.press('Tab');
	await expect(page.getByLabel('Priority')).toBeFocused();
	await tabTo(page, page.getByRole('button', { name: 'Send', exact: true }), 10);
	await page.keyboard.press('Enter');
	await expect(page.getByLabel('Message', { exact: true })).toBeFocused();
	await expect(page.getByLabel('Message', { exact: true })).toHaveValue('');

	await tabTo(page, page.getByRole('link', { name: 'See it in your inbox' }), 10);
	await page.keyboard.press('Enter');
	const card = page.getByRole('article', { name: 'Deploy', exact: true });
	await expect(card).toBeVisible();
	expect(await card.getByTestId('message-body').innerText()).toBe('first line\nsecond line');

	await tabTo(page, card.getByRole('button', { name: 'Delete message: Deploy' }));
	await page.keyboard.press('Enter');
	const dialog = page.getByRole('alertdialog', { name: 'Delete this message?' });
	await expect(dialog).toBeVisible();
	await tabTo(page, dialog.getByRole('button', { name: 'Delete message' }), 5);
	await page.keyboard.press('Enter');
	await expect(card).toHaveCount(0);
	await expect(dialog).toBeHidden();
	await expect(page.getByRole('heading', { level: 2, name: /Messages/ })).toBeFocused();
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
