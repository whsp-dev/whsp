import type { Page } from '@playwright/test';
import { generatePairingKeyPair } from '../../src/lib/crypto';
import { addTopic, axe, expect, PASSWORD, signUp, startCliLogin, test, topic, unlock, upgradeVault } from './fixtures';

// axe (WCAG 2.2 AA) on every /app page and state, in the dark theme and paper light. Each page has one main and one h1.

/**
 * Turns transitions and animations off (the heading's cursor blinks forever), so axe measures the colours a theme switch or a
 * dialog ends on, not a frame on the way: WebKit under load can still be fading a control's colour well after the switch.
 */
async function settle(page: Page) {
	await page.addStyleTag({
		content: '*, *::before, *::after { transition: none !important; animation: none !important; }'
	});
	await page.evaluate(() => Promise.allSettled(document.getAnimations().map((a) => a.finished)));
}

async function check(page: Page, what: string) {
	await settle(page);
	await expect(page.getByRole('main'), what).toHaveCount(1);
	await expect(page.getByRole('heading', { level: 1 }), what).toHaveCount(1);
	await page.getByRole('radio', { name: 'Dark' }).check();
	await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
	await settle(page);
	expect(await axe(page), `${what}, dark`).toEqual([]);
	await page.getByRole('radio', { name: 'Light' }).check();
	await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
	await settle(page);
	expect(await axe(page), `${what}, light`).toEqual([]);
}

test('sign in sign up and recover have no axe violations', async ({ page }) => {
	await page.goto('/app/sign-in');
	await check(page, 'sign in');
	await page.goto('/app/sign-up');
	await expect(page.getByLabel('Password strength')).toBeVisible();
	await page.getByLabel('Password', { exact: true }).fill('short');
	await check(page, 'sign up');
	await page.goto('/app/recover');
	await page.getByLabel('Email').fill('ada@example.com');
	await page.getByLabel('Recovery key').fill('whsp_rec_x');
	await page.getByRole('button', { name: 'Check recovery key' }).click();
	await expect(page.getByRole('alert')).toBeVisible();
	await check(page, 'recover with an error');
});

test('the recovery key step the topics and the lock screen have no axe violations', async ({ page }) => {
	await page.goto('/app/sign-up');
	await page.getByLabel('Email').fill(`a11y-${Date.now()}@example.com`);
	await page.getByLabel('Password', { exact: true }).fill('correct horse battery staple');
	await page.getByRole('button', { name: 'Create account' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Save your recovery key' })).toBeVisible();
	await check(page, 'recovery key');
});

test('topics with a revealed secret and the delete dialog have no axe violations', async ({ page }) => {
	await signUp(page);
	await check(page, 'no topics');
	await addTopic(page, 'backups');
	await topic(page, 'backups').getByRole('button', { name: 'Mute backups' }).click();
	await expect(topic(page, 'backups').getByTestId('muted-label')).toBeVisible();
	await addTopic(page, 'alerts');
	await topic(page, 'alerts').getByRole('button', { name: 'Reveal secret key' }).click();
	await page.getByRole('button', { name: 'Rename alerts' }).click();
	await check(page, 'topics');
	await page.getByRole('button', { name: 'Cancel' }).click();

	await topic(page, 'alerts').getByRole('button', { name: 'Delete alerts' }).click();
	await expect(page.getByRole('alertdialog')).toBeVisible();
	await settle(page);
	expect(await axe(page), 'delete dialog').toEqual([]);
	await page.keyboard.press('Escape');

	await page.reload();
	await expect(page.getByRole('heading', { level: 1, name: 'Unlock your vault' })).toBeVisible();
	await check(page, 'lock screen');
});

test('a vault a newer version saved has no axe violations', async ({ page, request }) => {
	const { email } = await signUp(page);
	await addTopic(page, 'alerts');
	await upgradeVault(request, email);
	await page.reload();
	await unlock(page);
	await expect(page.getByTestId('newer-vault')).toBeVisible();
	await check(page, 'newer vault read only');
});

test('the pairing page has no axe violations in any state', async ({ page, request }) => {
	await page.goto('/app/pair?code=ABCD-1234');
	await expect(page.getByRole('heading', { level: 1, name: 'This link is incomplete' })).toBeVisible();
	await check(page, 'pairing link incomplete');

	await signUp(page);
	const login = await startCliLogin(request);
	await page.goto(login.link);
	await expect(page.getByTestId('pairing-waiting')).toBeVisible();
	await check(page, 'unlock for a pairing');
	await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: 'Unlock' }).click();
	await expect(page.getByRole('button', { name: 'Approve sign-in' })).toBeVisible();
	await check(page, 'pairing ready');
	await page.getByRole('button', { name: 'Approve sign-in' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Sign-in approved' })).toBeVisible();
	await check(page, 'pairing approved');

	const other = await startCliLogin(request);
	const impostor = await generatePairingKeyPair();
	await page.goto(`/app/pair?code=${other.code}#pub=${impostor.publicKey}`);
	await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: 'Unlock' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Don’t approve this sign-in' })).toBeVisible();
	await check(page, 'pairing key mismatch');
});
