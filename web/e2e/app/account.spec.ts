import { addTopic, expect, PASSWORD, signIn, signUp, test, unlock } from './fixtures';

// Deleting an account from the web app, against the real whsp-server: the password again, then the account is gone everywhere.

test('a wrong password deletes nothing and the right one deletes the account for good', async ({ page }) => {
	const { email } = await signUp(page);
	await addTopic(page, 'alerts');
	// A second tab has its own session (keys live in a tab's memory), as another device would.
	const elsewhere = await page.context().newPage();
	await elsewhere.goto('/app/sign-in');
	await unlock(elsewhere);

	await page
		.getByRole('banner')
		.getByRole('link', { name: /^Account/ })
		.click();
	await expect(page.getByRole('heading', { level: 1, name: 'Account' })).toBeVisible();
	await expect(page.getByTestId('account-page-email')).toHaveText(email);
	await expect(page.getByRole('link', { name: 'What’s deleted and what’s kept' })).toHaveAttribute(
		'href',
		'/delete-account'
	);

	await page.getByLabel('Your password', { exact: true }).fill('not my password');
	await page.getByRole('button', { name: 'Delete account' }).click();
	await expect(page.getByRole('alert')).toHaveText('That isn’t your password, so nothing was deleted.');
	await expect(page.getByRole('heading', { level: 1, name: 'Account' })).toBeVisible();

	await page.getByLabel('Your password', { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: 'Delete account' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Sign in' })).toBeVisible();
	await expect(page.getByTestId('account-deleted')).toBeVisible();

	// The other tab's session went with the account: the server closed its live connection, which locks it.
	await expect(elsewhere.getByRole('heading', { level: 1, name: 'Unlock your vault' })).toBeVisible();
	await elsewhere.close();

	await signIn(page, email, PASSWORD);
	await expect(page.getByRole('alert')).toHaveText('That email and password don’t match an account.');
});
