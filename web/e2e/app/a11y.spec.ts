import type { Page } from '@playwright/test';
import { generatePairingKeyPair, seal } from '../../src/lib/crypto';
import { m } from '../../src/lib/paraglide/messages';
import { type Locale } from '../../src/lib/paraglide/runtime';
import {
	addTopic,
	controlLiveSocket,
	axe,
	expect,
	newDevice,
	openInbox,
	openSendForm,
	openTopics,
	PASSWORD,
	publish,
	publishMany,
	settle,
	signInAsAdmin,
	signOut,
	scrollToEnd,
	signUp,
	startCliLogin,
	test,
	topic,
	topicKeys,
	uniqueEmail,
	unlock,
	submitUnlock,
	upgradeVault
} from './fixtures';

// axe (WCAG 2.2 AA) on every /app page and state, in the dark theme and paper light. Each page has one main and one h1.

/**
 * Turns transitions and animations off (the heading's cursor blinks forever), so axe measures the colours a theme switch or a
 * dialog ends on, not a frame on the way: WebKit under load can still be fading a control's colour well after the switch.
 */
async function check(page: Page, what: string, locale: Locale = 'en-GB') {
	await settle(page);
	await expect(page.getByRole('main'), what).toHaveCount(1);
	await expect(page.getByRole('heading', { level: 1 }), what).toHaveCount(1);
	await page.getByRole('radio', { name: m.app_theme_dark({}, { locale }) }).check();
	await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
	await settle(page);
	expect(await axe(page), `${what}, dark`).toEqual([]);
	await page.getByRole('radio', { name: m.app_theme_light({}, { locale }) }).check();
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

test('what is new has no axe violations', async ({ page }) => {
	await page.goto('/app/changes');
	await expect(page.getByRole('heading', { level: 1, name: 'What’s new' })).toBeVisible();
	await check(page, 'what is new');
});

test('the recovery key step the topics and the lock screen have no axe violations', async ({ page }) => {
	await page.goto('/app/sign-up');
	// Unique across projects: two starting in the same millisecond made the same email, and the second sign-up was refused.
	await page.getByLabel('Email').fill(uniqueEmail());
	await page.getByLabel('Password', { exact: true }).fill('correct horse battery staple');
	await page.getByRole('button', { name: 'Create account' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Save your recovery key' })).toBeVisible();
	await check(page, 'recovery key');
});

test('topics with a revealed secret and the delete dialog have no axe violations', async ({ page }) => {
	await signUp(page);
	await openTopics(page);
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

test('a webhook topic with its url revealed and the way choice have no axe violations', async ({ page }) => {
	await signUp(page);
	await openTopics(page);
	await page.getByLabel('New topic').fill('front-door');
	await page.getByRole('radio', { name: /^Webhook/ }).check();
	await check(page, 'way choice');
	await page.getByRole('button', { name: 'Add topic' }).click();
	const card = topic(page, 'front-door');
	await card.getByRole('button', { name: 'Reveal webhook URL of front-door' }).click();
	await expect(card.getByTestId('webhook-url')).toContainText('/v1/hook/whsp_hook_');
	await card.getByRole('button', { name: 'New URL' }).click();
	await expect(page.getByRole('alertdialog')).toBeVisible();
	await settle(page);
	expect(await axe(page), 'new url dialog').toEqual([]);
	await page.getByRole('button', { name: 'Make new URL' }).click();
	await expect(page.getByRole('alertdialog')).toBeHidden();
	await check(page, 'webhook topic');
	await card.getByRole('tab', { name: 'Home Assistant' }).click();
	await check(page, 'webhook topic home assistant');
});

test('the account page with a refused password and the note after deleting have no axe violations', async ({
	page
}) => {
	await signUp(page);
	await page
		.getByRole('banner')
		.getByRole('link', { name: /^Account/ })
		.click();
	await expect(page.getByRole('heading', { level: 1, name: 'Account' })).toBeVisible();
	await check(page, 'account');
	await page.getByLabel('Your password', { exact: true }).fill('not my password');
	await page.getByRole('button', { name: 'Delete account' }).click();
	await expect(page.getByRole('alert')).toBeVisible();
	await check(page, 'account with a refused password');
	await page.getByLabel('Your password', { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: 'Delete account' }).click();
	await expect(page.getByTestId('account-deleted')).toBeVisible();
	await check(page, 'sign in after deleting');
});

test('the plan panel and the admin page have no axe violations', async ({ page }) => {
	await signInAsAdmin(page);
	await page
		.getByRole('banner')
		.getByRole('link', { name: /^Account/ })
		.click();
	await expect(page.getByTestId('plan-status')).toBeVisible();
	await page.getByRole('link', { name: m.account_admin_link() }).click();
	await expect(page.getByTestId('admin-accounts')).toBeVisible();
	await check(page, 'admin');
});

test('a vault newer than the web has no axe violations once it says so', async ({ page, request }) => {
	const { email } = await signUp(page);
	await addTopic(page, 'alerts');
	await upgradeVault(request, email);
	await page.reload();
	// The first unlock reloads the page for the current web; the second says the vault is newer still.
	await Promise.all([page.waitForEvent('load'), submitUnlock(page)]);
	await submitUnlock(page);
	await expect(page.getByRole('alert')).toContainText(m.error_newer_vault());
	await check(page, 'newer vault');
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

test('the inbox empty with messages and reconnecting and a topic’s send form have no axe violations', async ({
	page,
	request
}) => {
	const live = await controlLiveSocket(page);

	await signUp(page);
	await expect(page.getByTestId('inbox-empty')).toBeVisible();
	await check(page, 'inbox without topics');

	await addTopic(page, 'alerts');
	const keys = await topicKeys(page, 'alerts');
	await openInbox(page);
	await expect(page.getByTestId('live-status')).toHaveText('Live');
	await check(page, 'inbox without messages');

	for (const [priority, title] of [
		[5, 'Disk full'],
		[3, 'Backup done'],
		[1, 'Weekly report']
	] as const) {
		const response = await request.post(`/v1/topics/${keys.topicId}`, {
			data: {
				version: 1,
				ciphertext: await seal(keys.publishKey, {
					title,
					body: 'nas-01\nsee the log',
					priority,
					tags: ['nas'],
					click_url: 'https://example.com/log',
					actions: [{ label: 'Open', url: 'javascript:void(0)' }]
				}),
				ttl_seconds: 3_600,
				priority
			}
		});
		expect(response.status()).toBe(202);
	}
	await expect(page.getByTestId('message')).toHaveCount(3);
	await page.getByTestId('cli-panel').locator('summary').click();
	await check(page, 'inbox with messages and the terminal steps open');

	// The confirm before a message is deleted, as it asks and with a refusal in it, in each theme. A theme is picked before it
	// opens: the page under it can't be reached while it's open.
	const dialog = page.getByRole('alertdialog', { name: 'Delete this message?' });
	const route = /\/v1\/topics\/[^/]+\/messages\/[^/?]+$/;
	await page.route(route, (r) => r.abort('internetdisconnected'));
	for (const theme of ['dark', 'light'] as const) {
		await page.getByRole('radio', { name: theme === 'dark' ? m.app_theme_dark() : m.app_theme_light() }).check();
		await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
		await page
			.getByTestId('message')
			.first()
			.getByRole('button', { name: /^Delete message/ })
			.click();
		await expect(dialog).toBeVisible();
		await settle(page);
		expect(await axe(page), `message delete confirm, ${theme}`).toEqual([]);
		await dialog.getByRole('button', { name: 'Delete message' }).click();
		await expect(dialog.getByRole('alert')).not.toBeEmpty();
		// Off the button it pressed: axe measures the button at rest, not its hover.
		await page.mouse.move(0, 0);
		await settle(page);
		expect(await axe(page), `message delete confirm refused, ${theme}`).toEqual([]);
		await dialog.getByRole('button', { name: 'Keep it' }).click();
		await expect(dialog).toBeHidden();
	}
	await page.unroute(route);

	await live.drop();
	await expect(page.getByTestId('live-status')).toHaveText('Reconnecting…');
	await check(page, 'inbox reconnecting');

	const form = await openSendForm(page, 'alerts');
	await form.locator('summary').click();
	await form.getByLabel('Message', { exact: true }).fill('hello');
	await form.getByRole('button', { name: 'Send', exact: true }).click();
	await expect(form.getByRole('status')).toContainText('and sent');
	await check(page, 'a topic with its send form open');
});

test('the paged inbox with a failed page at its end and searching has no axe violations', async ({
	browser,
	page,
	request
}) => {
	test.setTimeout(120_000);
	const { email } = await signUp(page);
	await addTopic(page, 'alerts');
	const keys = await topicKeys(page, 'alerts');
	await publishMany(request, [keys], 60, (i) => ({ title: `Report ${String(i)}`, body: 'nas-01', tags: ['nas'] }));
	// A new device: an empty cache, so the newest page comes from the server and older ones are left.
	const device = await newDevice(browser, email);
	const other = device.page;
	try {
		await openInbox(other);
		await expect(other.getByTestId('message-count')).toHaveText('50+');
		await check(other, 'inbox with older messages to load');

		await other.route(/\/v1\/account\/messages\?.*before=/, (route) => route.abort());
		await scrollToEnd(other);
		await expect(other.getByText('Older messages couldn’t be loaded.')).toBeVisible();
		await check(other, 'inbox with a page that failed');

		await other.unroute(/\/v1\/account\/messages\?.*before=/);
		await other.getByRole('button', { name: 'Load older messages' }).click();
		await expect(other.getByTestId('history-end')).toBeVisible();
		await check(other, 'inbox at the end of its history');

		await other.getByLabel('Search messages').fill('report 5');
		await expect(other.getByTestId('search-progress')).toContainText('every message the server holds');
		await check(other, 'inbox searching');
	} finally {
		await device.close();
	}
});

test('the account lock and auth pages switched to german have no axe violations', async ({ page }) => {
	await signUp(page);
	await page
		.getByRole('banner')
		.getByRole('link', { name: new RegExp(`^${m.app_account_link({}, { locale: 'en-GB' })}`) })
		.click();
	await expect(page.getByRole('heading', { level: 1, name: m.account_title({}, { locale: 'en-GB' }) })).toBeVisible();
	await Promise.all([
		page.waitForEvent('load'),
		page
			.getByTestId('language-panel')
			.getByLabel(m.app_language_label({}, { locale: 'en-GB' }))
			.selectOption('de')
	]);
	await expect(page.locator('html')).toHaveAttribute('lang', 'de');
	await check(page, 'de lock screen', 'de');

	await unlock(page, 'inbox', 'de');
	await page
		.getByRole('banner')
		.getByRole('link', { name: new RegExp(`^${m.app_account_link({}, { locale: 'de' })}`) })
		.click();
	await expect(page.getByRole('heading', { level: 1, name: m.account_title({}, { locale: 'de' }) })).toBeVisible();
	await check(page, 'de account', 'de');

	await signOut(page, 'de');
	await check(page, 'de sign in', 'de');
	await page.goto('/app/sign-up');
	await expect(page.getByRole('heading', { level: 1, name: m.signup_heading({}, { locale: 'de' }) })).toBeVisible();
	await check(page, 'de sign up', 'de');
	await page.goto('/app/recover');
	await expect(
		page.getByRole('heading', { level: 1, name: m.recover_heading_key({}, { locale: 'de' }) })
	).toBeVisible();
	await check(page, 'de recover', 'de');
});

test('topics send form and inbox switched to german have no axe violations', async ({ page, request }) => {
	await signUp(page);
	await page
		.getByRole('banner')
		.getByRole('link', { name: new RegExp(`^${m.app_account_link({}, { locale: 'en-GB' })}`) })
		.click();
	await Promise.all([
		page.waitForEvent('load'),
		page
			.getByTestId('language-panel')
			.getByLabel(m.app_language_label({}, { locale: 'en-GB' }))
			.selectOption('de')
	]);
	await expect(page.locator('html')).toHaveAttribute('lang', 'de');
	await unlock(page, 'inbox', 'de');
	await check(page, 'de inbox without topics', 'de');

	await addTopic(page, 'alerts', 'de');
	const keys = await topicKeys(page, 'alerts', 'de');
	await topic(page, 'alerts')
		.getByRole('button', { name: m.topic_secret_reveal({}, { locale: 'de' }) })
		.click();
	const form = await openSendForm(page, 'alerts', 'de');
	await form.getByLabel(m.send_body_label({}, { locale: 'de' }), { exact: true }).fill('hallo');
	await check(page, 'de topics with secret and send form', 'de');

	await publish(request, keys, { title: 'Disk full', body: 'nas-01', priority: 5, tags: ['nas'] });
	await openInbox(page, 'de');
	await expect(page.getByTestId('message')).toHaveCount(1);
	await check(page, 'de inbox with message', 'de');
});
