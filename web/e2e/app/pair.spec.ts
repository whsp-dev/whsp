import type { APIRequestContext, Page } from '@playwright/test';
import { decodeKeyBase64Url, decryptVault, generatePairingKeyPair } from '../../src/lib/crypto';
import {
	addTopic,
	collectBundle,
	expect,
	PASSWORD,
	signIn,
	signOut,
	signUp,
	startCliLogin,
	test,
	uniqueEmail,
	type CliLogin
} from './fixtures';

// `whsp login` approved from /app/pair against a real whsp-server: the test plays the CLI (its key pair, start and poll) and
// opens what the browser sealed with the CLI's private key, as the CLI does.

async function unlock(page: Page) {
	await expect(page.getByRole('heading', { level: 1, name: 'Unlock your vault' })).toBeVisible();
	await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: 'Unlock' }).click();
}

async function expectPairing(page: Page, login: CliLogin) {
	await expect(page.getByRole('heading', { level: 1, name: 'Approve a sign-in' })).toBeVisible();
	await expect(page.getByTestId('pair-code')).toHaveText(login.code);
	await expect(page.getByTestId('pair-device')).toHaveText('build-box');
	await expect(page).toHaveURL(`/app/pair?code=${login.code}#pub=${login.cli.publicKey}`);
}

/** The CLI's view once the browser approved: its account, and a vault key that opens the vault with [topics]. */
async function expectSignedIn(request: APIRequestContext, login: CliLogin, email: string, topics: string[]) {
	const bundle = await collectBundle(request, login);
	expect(bundle?.email).toBe(email);
	const vault = await request.get('/v1/account/vault', {
		headers: { authorization: `Bearer ${bundle?.token ?? ''}` }
	});
	expect(vault.status()).toBe(200);
	const record = (await vault.json()) as { encrypted_vault: string };
	const opened = await decryptVault(decodeKeyBase64Url(bundle?.vault_data_key ?? ''), record.encrypted_vault);
	expect(opened.topics.map((t) => t.name)).toEqual(topics);
}

test('a signed out visitor signs in and comes back to approve the cli', async ({ page, request }) => {
	const errors: string[] = [];
	page.on('pageerror', (error) => errors.push(error.message));
	const { email } = await signUp(page);
	await addTopic(page, 'alerts');
	await signOut(page);

	const login = await startCliLogin(request);
	await page.goto(login.link);
	await expect(page).toHaveURL(`/app/sign-in?pair=${login.code}#pub=${login.cli.publicKey}`);
	await expect(page.getByTestId('pairing-waiting')).toContainText(login.code);
	await signIn(page, email, PASSWORD);
	await expectPairing(page, login);
	expect(await collectBundle(request, login)).toBeNull();

	await page.getByRole('button', { name: 'Approve sign-in' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Sign-in approved' })).toBeVisible();
	await expect(page.getByRole('main')).toContainText(`build-box is signed in as ${email}`);
	await expectSignedIn(request, login, email, ['alerts']);
	expect(errors).toEqual([]);
});

test('a locked visitor unlocks and approves without losing the link', async ({ page, request }) => {
	const { email } = await signUp(page);
	const login = await startCliLogin(request);
	await page.goto(login.link);
	await expect(page).toHaveURL(`/app/sign-in?pair=${login.code}#pub=${login.cli.publicKey}`);
	await unlock(page);
	await expectPairing(page, login);
	await page.getByRole('button', { name: 'Approve sign-in' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Sign-in approved' })).toBeVisible();
	await expectSignedIn(request, login, email, []);
});

test('a new account made from the link comes back to the pairing', async ({ page, request }) => {
	const login = await startCliLogin(request);
	await page.goto(login.link);
	await page.getByRole('link', { name: 'Create one' }).click();
	await expect(page).toHaveURL(`/app/sign-up?pair=${login.code}#pub=${login.cli.publicKey}`);
	await page.getByLabel('Email').fill(uniqueEmail());
	await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: 'Create account' }).click();
	const key = (await page.getByTestId('recovery-key').innerText()).trim();
	await page.getByLabel('Type the last 6 characters of the key').fill(key.slice(-6));
	await page.getByRole('button', { name: 'I’ve saved it: continue' }).click();
	await expectPairing(page, login);
});

test('a key that is not the one the server holds is not approved', async ({ page, request }) => {
	await signUp(page);
	const login = await startCliLogin(request);
	const impostor = await generatePairingKeyPair();
	await page.goto(`/app/pair?code=${login.code}#pub=${impostor.publicKey}`);
	await unlock(page);
	await expect(page.getByRole('heading', { level: 1, name: 'Don’t approve this sign-in' })).toBeVisible();
	await expect(page.getByRole('alert')).toContainText('isn’t the one the server holds');
	await expect(page.getByRole('button', { name: 'Approve sign-in' })).toHaveCount(0);
	expect(await collectBundle(request, login)).toBeNull();
});

test('a code approved already and then collected says so', async ({ page, request }) => {
	await signUp(page);
	const login = await startCliLogin(request);
	await page.goto(login.link);
	await unlock(page);
	await page.getByRole('button', { name: 'Approve sign-in' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Sign-in approved' })).toBeVisible();

	// The same URL again is only a jump to its fragment in Chromium: load something else first, so the link opens a new page.
	await page.goto('about:blank');
	await page.goto(login.link);
	await unlock(page);
	await expect(page.getByRole('heading', { level: 1, name: 'Already approved' })).toBeVisible();
	await expect(page.getByRole('button', { name: 'Approve sign-in' })).toHaveCount(0);

	expect(await collectBundle(request, login)).not.toBeNull();
	await page.goto('about:blank');
	await page.goto(login.link);
	await unlock(page);
	await expect(page.getByRole('heading', { level: 1, name: 'This code has expired' })).toBeVisible();
	await expect(page.getByRole('main')).toContainText('Run whsp login again for a new code.');
});

test('a link without its key says what is missing before any sign-in', async ({ page }) => {
	await page.goto('/app/pair?code=ABCD-1234');
	await expect(page.getByRole('heading', { level: 1, name: 'This link is incomplete' })).toBeVisible();
	await expect(page.getByRole('main')).toContainText('#pub=');
	await expect(page).toHaveURL('/app/pair?code=ABCD-1234');
});

test('recovering from the link comes back to the pairing', async ({ page, request }) => {
	const { email, recoveryKey } = await signUp(page);
	await signOut(page);
	const login = await startCliLogin(request);
	await page.goto(login.link);
	await page.getByRole('link', { name: 'Forgot password?' }).click();
	await expect(page).toHaveURL(`/app/recover?pair=${login.code}#pub=${login.cli.publicKey}`);
	await page.getByLabel('Email').fill(email);
	await page.getByLabel('Recovery key').fill(recoveryKey);
	await page.getByRole('button', { name: 'Check recovery key' }).click();
	await page.getByLabel('New password', { exact: true }).fill('a different long passphrase');
	await page.getByRole('button', { name: 'Set new password' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Save your new recovery key' })).toBeVisible();
	const key = (await page.getByTestId('recovery-key').innerText()).trim();
	await page.getByLabel('Type the last 6 characters of the key').fill(key.slice(-6));
	await page.getByRole('button', { name: 'I’ve saved it: continue' }).click();
	await expectPairing(page, login);
});
