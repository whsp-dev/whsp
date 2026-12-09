import { readFile } from 'node:fs/promises';
import { deriveTopicIdFromPublic, open, seal } from '../../src/lib/crypto';
import { m } from '../../src/lib/paraglide/messages';
import {
	addTopic,
	inboxMessage,
	openInbox,
	openTopics,
	confirmRecoveryKey,
	expect,
	PASSWORD,
	publish,
	signIn,
	signOut,
	signUp,
	storedCache,
	test,
	topic,
	topicKeys,
	uniqueEmail,
	unlock,
	submitUnlock,
	upgradeVault
} from './fixtures';

function markupText(parts: readonly { type: string; name?: string; value?: string }[], tag: string): string {
	let inside = false;
	let out = '';
	for (const part of parts) {
		if (part.type === 'markup-start' && part.name === tag) inside = true;
		else if (part.type === 'markup-end' && part.name === tag) inside = false;
		else if (inside && part.type === 'text' && part.value !== undefined) out += part.value;
	}
	return out;
}

const NEW_PASSWORD = 'a different long passphrase';

test('an account signs up keeps a topic signs back in and recovers with its key', async ({ page }) => {
	const errors: string[] = [];
	page.on('pageerror', (error) => errors.push(error.message));

	await page.goto('/app');
	await expect(page).toHaveURL(/\/app\/sign-in$/);
	await page.getByRole('link', { name: 'Create one' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Create an account' })).toBeVisible();
	const email = uniqueEmail();
	await page.getByLabel('Email').fill(email);
	await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: 'Create account' }).click();

	await expect(page.getByRole('heading', { level: 1, name: 'Save your recovery key' })).toBeVisible();
	const shown = (await page.getByTestId('recovery-key').innerText()).trim();
	const downloading = page.waitForEvent('download');
	await page.getByRole('button', { name: 'Download to print' }).click();
	const download = await downloading;
	expect(download.suggestedFilename()).toBe(`whsp-recovery-key-${email.replace('@', '_')}.txt`);
	expect(await readFile(await download.path(), 'utf8')).toContain(`\n${shown}\n`);
	await page.getByLabel('Type the last 6 characters of the key').fill('wrong!');
	await page.getByRole('button', { name: 'Continue', exact: true }).click();
	await expect(page.getByRole('alert')).toContainText('That isn’t how the key ends');
	const recoveryKey = await confirmRecoveryKey(page);

	await addTopic(page, 'alerts');
	const publishKey = await topic(page, 'alerts').getByTestId('publish-key').innerText();
	expect(publishKey).toMatch(/^whsp_pub_/);
	await expect(topic(page, 'alerts')).toContainText(`whsp pub --pub ${publishKey} "`);

	await signOut(page);
	await signIn(page, email, PASSWORD);
	await openTopics(page);
	await expect(topic(page, 'alerts').getByTestId('publish-key')).toHaveText(publishKey);

	await signOut(page);
	await page.getByRole('link', { name: 'Forgot password?' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Recover your account' })).toBeVisible();
	await page.getByLabel('Email').fill(email);
	await page.getByLabel('Recovery key').fill(recoveryKey);
	await page.getByRole('button', { name: 'Check recovery key' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Choose a new password' })).toBeVisible();
	await page.getByLabel('New password', { exact: true }).fill(NEW_PASSWORD);
	await page.getByRole('button', { name: 'Set new password' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Save your new recovery key' })).toBeVisible();
	const newRecoveryKey = await confirmRecoveryKey(page);
	expect(newRecoveryKey).not.toBe(recoveryKey);
	await openTopics(page);
	await expect(topic(page, 'alerts').getByTestId('publish-key')).toHaveText(publishKey);

	await signOut(page);
	await signIn(page, email, PASSWORD);
	await expect(page.getByRole('alert')).toHaveText('That email and password don’t match an account.');
	await page.getByLabel('Password', { exact: true }).fill(NEW_PASSWORD);
	await page.getByRole('button', { name: 'Sign in' }).click();
	await openTopics(page);
	await expect(topic(page, 'alerts').getByTestId('publish-key')).toHaveText(publishKey);
	expect(errors).toEqual([]);
});

test('a reload locks the vault and nothing secret is left in storage', async ({ page, request }) => {
	const { email } = await signUp(page);
	await addTopic(page, 'deploys');
	const keys = await topicKeys(page, 'deploys');
	await publish(request, keys, { title: 'Release', body: 'shipped the secret plan' });
	await openInbox(page);
	await expect(inboxMessage(page, 'Release')).toBeVisible();
	const stored = await page.evaluate(() => ({
		local: JSON.stringify(Object.fromEntries(Object.keys(localStorage).map((k) => [k, localStorage.getItem(k)]))),
		session: JSON.stringify(Object.fromEntries(Object.keys(sessionStorage).map((k) => [k, sessionStorage.getItem(k)]))),
		cookies: document.cookie
	}));
	// Besides the email to sign in with, only the day What's new was last seen: nothing secret.
	const seen = { 'whsp.email': email, 'whsp.changes.seen': expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/) as unknown };
	expect({ ...stored, local: JSON.parse(stored.local) as unknown }).toEqual({
		local: seen,
		session: '{}',
		cookies: ''
	});

	// The one database is the inbox's cache: each message as the server sent it, the cursor, and how far this clock is off the
	// server's. Nothing in it opens anything.
	await expect.poll(async () => (await storedCache(page)).messages.length).toBe(1);
	const cache = await storedCache(page);
	expect(cache.databases).toEqual(['whsp-cache']);
	expect(cache.messages.map((m) => Object.keys(m).sort())).toEqual([
		['ciphertext', 'created_at_ms', 'expires_at_ms', 'id', 'priority', 'seq', 'topic_id', 'version']
	]);
	expect(cache.meta).toEqual([
		{ account_id: expect.any(String), cursor: 1, floors: { '*:1': 0 }, clock_offset_ms: expect.any(Number) }
	]);
	const written = JSON.stringify(cache);
	for (const secret of ['whsp_tok_', 'whsp_sec_', 'whsp_pub_', PASSWORD, email, 'Release', 'secret plan'])
		expect(written).not.toContain(secret);

	await page.reload();
	await expect(page.getByRole('heading', { level: 1, name: 'Unlock your vault' })).toBeVisible();
	await expect(page.getByTestId('locked-email')).toHaveText(email);
	await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: 'Unlock' }).click();
	await expect(inboxMessage(page, 'Release')).toBeVisible();
	await openTopics(page);
	await expect(topic(page, 'deploys')).toBeVisible();

	// Signing out forgets the email and deletes the cache. What's new stays seen: it's the browser's, not the account's.
	await signOut(page);
	expect(await page.evaluate(() => Object.keys(localStorage))).toEqual(['whsp.changes.seen']);
	expect((await storedCache(page)).databases).toEqual([]);
});

test('a locked vault can be left for another account', async ({ page }) => {
	await signUp(page);
	await page.reload();
	await page.getByRole('button', { name: 'Switch account' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Sign in' })).toBeVisible();
	await expect(page.getByLabel('Email')).toHaveValue('');
});

test('signing out from the lock screen forgets the account', async ({ page }) => {
	const { email } = await signUp(page);
	await page.reload();
	await expect(page.getByTestId('locked-email')).toHaveText(email);
	await page.getByRole('button', { name: 'Sign out' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Sign in' })).toBeVisible();
	await expect(page.getByLabel('Email')).toHaveValue('');
	await expect(page.getByRole('button', { name: 'Sign out' })).toHaveCount(0);
	expect(await page.evaluate(() => localStorage.getItem('whsp.email'))).toBeNull();
});

test('the password is shown and hidden again on request', async ({ page }) => {
	await page.goto('/app/sign-in');
	const password = page.getByLabel('Password', { exact: true });
	await password.fill(PASSWORD);
	await expect(password).toHaveAttribute('type', 'password');
	await page.getByRole('button', { name: 'Show password' }).click();
	await expect(password).toHaveAttribute('type', 'text');
	await expect(password).toHaveValue(PASSWORD);
	await page.getByRole('button', { name: 'Hide password' }).click();
	await expect(password).toHaveAttribute('type', 'password');
});

test('the email and password fields are the same width', async ({ page }) => {
	await page.goto('/app/sign-in');
	const email = await page.getByLabel('Email').boundingBox();
	const password = await page.getByLabel('Password', { exact: true }).boundingBox();
	expect(password?.width).toBe(email?.width);
	expect(password?.x).toBe(email?.x);
});

test('a topic is renamed shows its secret key on request and is deleted after confirming', async ({ page }) => {
	await signUp(page);
	await addTopic(page, 'alerts');
	await expect(page.getByRole('alert')).toHaveCount(0);
	await page.getByLabel('New topic').fill('ALERTS');
	await page.getByRole('button', { name: 'Add topic' }).click();
	await expect(page.getByRole('alert')).toHaveText('You already have a topic with that name.');

	const card = topic(page, 'alerts');
	await card.getByRole('button', { name: 'Rename alerts' }).click();
	await page.getByLabel('New name for alerts').fill('pager');
	await page.getByRole('button', { name: 'Save' }).click();
	const pager = topic(page, 'pager');
	await expect(pager).toBeVisible();

	await expect(pager.getByTestId('secret-key')).toHaveCount(0);
	const reveal = pager.getByRole('button', { name: 'Reveal secret key' });
	await expect(reveal).toHaveAttribute('aria-expanded', 'false');
	await reveal.click();
	await expect(pager.getByTestId('secret-key')).toHaveText(/^whsp_sec_/);
	// The keys and the snippet wrap or scroll inside the card: the page itself never scrolls sideways, on a phone least of all.
	// At most 0: the scrollbar's reserved gutter can make the page narrower than the window, never wider.
	expect(
		await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
	).toBeLessThanOrEqual(0);
	await pager.getByRole('button', { name: 'Hide secret key' }).click();
	await expect(pager.getByTestId('secret-key')).toHaveCount(0);

	await pager.getByRole('button', { name: 'Delete pager' }).click();
	const dialog = page.getByRole('alertdialog', { name: 'Delete “pager”?' });
	await dialog.getByRole('button', { name: 'Keep it' }).click();
	await expect(pager).toBeVisible();
	// A refusal (here, no connection) shows in the confirm, which stays for another try; the card stays as it was.
	let refuse = true;
	await page.route('**/v1/account/vault', async (route) => {
		if (!refuse || route.request().method() !== 'PUT') return route.fallback();
		refuse = false;
		return route.abort('internetdisconnected');
	});
	await pager.getByRole('button', { name: 'Delete pager' }).click();
	await dialog.getByRole('button', { name: 'Delete topic' }).click();
	await expect(dialog.getByRole('alert')).not.toBeEmpty();
	await expect(pager).toBeVisible();
	await dialog.getByRole('button', { name: 'Delete topic' }).click();
	await expect(pager).toHaveCount(0);
	await expect(dialog).toBeHidden();
	await expect(page.getByText('No topics yet.')).toBeVisible();
	await expect(page.getByRole('heading', { level: 1, name: 'Topics' })).toBeFocused();
});

test('a topic is muted and unmuted and stays so after a reload', async ({ page }) => {
	await signUp(page);
	await addTopic(page, 'alerts');
	await addTopic(page, 'backups');
	const backups = topic(page, 'backups');
	const mute = backups.getByRole('button', { name: 'Mute backups' });
	await expect(mute).toHaveAttribute('aria-pressed', 'false');
	await mute.click();
	await expect(mute).toHaveAttribute('aria-pressed', 'true');
	await expect(backups.getByTestId('muted-label')).toBeVisible();
	await expect(backups).toHaveAttribute('data-muted', 'true');
	await expect(topic(page, 'alerts')).toHaveAttribute('data-muted', 'false');

	await page.reload();
	await unlock(page);
	await expect(mute).toHaveAttribute('aria-pressed', 'true');
	await mute.click();
	await expect(mute).toHaveAttribute('aria-pressed', 'false');
	await expect(backups.getByTestId('muted-label')).toHaveCount(0);
	await page.reload();
	await unlock(page);
	await expect(mute).toHaveAttribute('aria-pressed', 'false');
});

test('a vault a newer version saved reloads the page once then says to use the app', async ({ page, request }) => {
	const { email } = await signUp(page);
	await addTopic(page, 'alerts');
	await upgradeVault(request, email);
	await page.reload();
	let loads = 0;
	page.on('load', () => loads++);

	// The server serves the current web, so a reload is the update: the lock screen again, nothing opened.
	await Promise.all([page.waitForEvent('load'), submitUnlock(page)]);
	expect(loads).toBe(1);
	// Still too old after a reload (the server's web is older than the vault): it says so rather than reload again.
	await submitUnlock(page);
	await expect(page.getByRole('alert')).toContainText(m.error_newer_vault());
	expect(loads).toBe(1);
	await expect(page.getByText('alerts')).toHaveCount(0);
});

test('a topic made here takes messages sealed with its publish key until it is deleted', async ({ page, request }) => {
	await signUp(page);
	await addTopic(page, 'alerts');
	const card = topic(page, 'alerts');
	const publishKey = (await card.getByTestId('publish-key').innerText()).trim();
	await card.getByRole('button', { name: 'Reveal secret key' }).click();
	const secretKey = (await card.getByTestId('secret-key').innerText()).trim();
	const topicId = await deriveTopicIdFromPublic(publishKey);

	// What a script given only the publish key does: seal here, post to the relay, no session.
	const post = async () =>
		request.post(`/v1/topics/${topicId}`, {
			data: { version: 1, ciphertext: await seal(publishKey, { body: 'backup finished' }) }
		});
	expect((await post()).status()).toBe(202);
	const stored = (await (await request.get(`/v1/topics/${topicId}/messages`)).json()) as { ciphertext: string }[];
	expect(stored).toHaveLength(1);
	expect((await open(secretKey, topicId, stored[0]?.ciphertext ?? '')).body).toBe('backup finished');

	await card.getByRole('button', { name: 'Delete alerts' }).click();
	await page.getByRole('alertdialog').getByRole('button', { name: 'Delete topic' }).click();
	await expect(card).toHaveCount(0);
	const refused = await post();
	expect(refused.status()).toBe(404);
	expect(((await refused.json()) as { error: string }).error).toBe('unknown_topic');
});

test('an edit saved on another device is kept when this one saves', async ({ browser, page }) => {
	const { email } = await signUp(page);
	const other = await browser.newPage({ baseURL: page.url() });
	try {
		await other.goto('/app/sign-in');
		await signIn(other, email, PASSWORD);
		await addTopic(other, 'from the laptop');
		await addTopic(page, 'from the phone');
		await expect(topic(page, 'from the laptop')).toBeVisible();
	} finally {
		await other.close();
	}
});

test('a recovery key that is not one is refused before the server is asked', async ({ page }) => {
	const requests: string[] = [];
	page.on('request', (request) => requests.push(new URL(request.url()).pathname));
	await page.goto('/app/recover');
	await page.getByLabel('Email').fill(uniqueEmail());
	await page.getByLabel('Recovery key').fill('whsp_rec_tooshort');
	await page.getByRole('button', { name: 'Check recovery key' }).click();
	await expect(page.getByRole('alert')).toContainText('That isn’t a whsp recovery key');
	expect(requests.filter((path) => path.startsWith('/v1/'))).toEqual([]);
});

test('create account waits for the human check and again after its pass expires', async ({ page }) => {
	// The test server has no Turnstile: the config names a site key, and a stand-in for Cloudflare's script passes or expires on
	// request, so nothing leaves the machine.
	await page.route('**/v1/config', (route) =>
		route.fulfill({ json: { version: 1, allow_signup: true, turnstile_site_key: '1x00000000000000000000AA' } })
	);
	await page.route('https://challenges.cloudflare.com/**', (route) =>
		route.fulfill({
			contentType: 'text/javascript',
			body: `window.turnstile = {
				render(element, options) {
					for (const [name, act] of [['Pass the check', () => options.callback('passed')], ['Expire the pass', () => options['expired-callback']()]]) {
						const button = document.createElement('button');
						button.type = 'button';
						button.textContent = name;
						button.onclick = act;
						element.append(button);
					}
					return 'widget';
				},
				reset() {},
				remove() {}
			};`
		})
	);
	await page.goto('/app/sign-up');
	await page.getByLabel('Email').fill(uniqueEmail());
	await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
	const create = page.getByRole('button', { name: 'Create account' });
	await expect(create).toBeDisabled();
	await expect(create).toHaveAccessibleDescription('Finish the human check to continue.');

	await page.getByRole('button', { name: 'Pass the check' }).click();
	await expect(create).toBeEnabled();
	await expect(page.getByText('Finish the human check to continue.')).toBeHidden();

	await page.getByRole('button', { name: 'Expire the pass' }).click();
	await expect(create).toBeDisabled();
});

test('choosing a language stores whsp.locale without creating whsp push', async ({ page }) => {
	await signUp(page);
	await page
		.getByRole('banner')
		.getByRole('link', { name: /^Account/ })
		.click();
	await expect(page.getByRole('heading', { level: 1, name: 'Account' })).toBeVisible();
	expect(await page.evaluate(() => localStorage.getItem('whsp.locale'))).toBeNull();

	await page.getByLabel('Language').selectOption('en-GB');
	await expect.poll(() => page.evaluate(() => localStorage.getItem('whsp.locale'))).toBe('en-GB');
	expect((await storedCache(page)).databases).toEqual(['whsp-cache']);
});

test.describe('german app flow', () => {
	test.use({ locale: 'de-DE' });

	test('an account signs up adds a topic reads inbox opens account and signs out in german without horizontal overflow', async ({
		page,
		request
	}) => {
		const checkOverflow = async () => {
			expect(
				await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
			).toBeLessThanOrEqual(0);
		};

		await page.goto('/app');
		await expect(page).toHaveURL(/\/app\/sign-in$/);
		await expect(page.locator('html')).toHaveAttribute('lang', 'de');
		await expect(page.getByRole('heading', { level: 1, name: m.signin_heading({}, { locale: 'de' }) })).toBeVisible();
		await checkOverflow();

		const createLink = markupText(m.signin_no_account.parts({}, { locale: 'de' }), 'link');
		await page.getByRole('link', { name: createLink }).click();
		await expect(page.getByRole('heading', { level: 1, name: m.signup_heading({}, { locale: 'de' }) })).toBeVisible();
		await page.getByLabel(m.signup_email_label({}, { locale: 'de' })).fill(uniqueEmail());
		await page.getByLabel(m.signup_password_label({}, { locale: 'de' }), { exact: true }).fill(PASSWORD);
		await page.getByRole('button', { name: m.signup_submit({}, { locale: 'de' }) }).click();

		await expect(
			page.getByRole('heading', { level: 1, name: m.signup_heading_saved({}, { locale: 'de' }) })
		).toBeVisible();
		await expect(page.getByRole('button', { name: m.app_recovery_key_copy({}, { locale: 'de' }) })).toBeVisible();
		await expect(page.getByRole('button', { name: m.app_recovery_key_download({}, { locale: 'de' }) })).toBeVisible();
		await checkOverflow();
		await confirmRecoveryKey(page, 'de');

		await addTopic(page, 'alerts', 'de');
		const card = topic(page, 'alerts');
		await card.getByRole('button', { name: m.topic_secret_reveal({}, { locale: 'de' }) }).click();
		await expect(card.getByTestId('secret-key')).toHaveText(/^whsp_sec_/);
		await checkOverflow();

		const keys = await topicKeys(page, 'alerts', 'de');
		await publish(request, keys, { title: 'Platte fast voll', body: 'nas-01 ist zu 91 % belegt' });
		await openInbox(page, 'de');
		await expect(inboxMessage(page, 'Platte fast voll')).toBeVisible();
		await checkOverflow();

		await page
			.getByRole('banner')
			.getByRole('link', { name: new RegExp(`^${m.app_account_link({}, { locale: 'de' })}`) })
			.click();
		await expect(page.getByRole('heading', { level: 1, name: m.account_title({}, { locale: 'de' }) })).toBeVisible();
		await expect(
			page.getByRole('heading', { level: 2, name: m.account_language_heading({}, { locale: 'de' }) })
		).toBeVisible();
		await expect(
			page.getByRole('heading', { level: 2, name: m.account_delete_heading({}, { locale: 'de' }) })
		).toBeVisible();
		await checkOverflow();

		await signOut(page, 'de');
		await expect(page.getByRole('heading', { level: 1, name: m.signin_heading({}, { locale: 'de' }) })).toBeVisible();
		await checkOverflow();
	});
});
