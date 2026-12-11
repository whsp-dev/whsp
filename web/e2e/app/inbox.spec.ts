import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { APP_URL } from '../ports';
import {
	accountToken,
	addTopic,
	controlLiveSocket,
	expect,
	inboxMessage,
	openInbox,
	openSendForm,
	PASSWORD,
	publish,
	scrollToEnd,
	signUp,
	test,
	topicKeys,
	unlock
} from './fixtures';
import { CLI_RUNS_HERE, runCli, startCli } from './whsp-cli';

// The live inbox against the real whsp-server: what arrives shows up without a reload, and what the relay removes (a delete in
// any tab, a message pushed out by the topic's cap, one deleted while the connection was down) leaves every screen.

test('a message sent from a topic appears live and a delete in one tab removes it from another', async ({ page }) => {
	await signUp(page);
	await addTopic(page, 'alerts');
	await openInbox(page);
	await expect(page.getByTestId('live-status')).toHaveText('Live');
	await expect(page.getByTestId('inbox-empty')).toContainText('No messages');

	const other = await page.context().newPage();
	try {
		await other.goto('/app');
		await unlock(other, 'inbox');

		const form = await openSendForm(page, 'alerts');
		await form.getByLabel('Title').fill('Backup');
		await form.getByLabel('Message', { exact: true }).fill('nas-01 finished\nin 4 min, 12 GB');
		await expect(form.locator('summary')).toHaveText('Priority default · kept 3 days');
		await form.locator('summary').click();
		await form.getByLabel('Priority').selectOption({ label: '4 · high' });
		await form.getByLabel('Keep for').selectOption({ label: '1 hour' });
		await expect(form.locator('summary')).toHaveText('Priority high · kept 1 hour');
		const button = form.locator('button[type=submit]');
		await button.click();
		// It says what it's doing, then that it's done, then is ready again.
		await expect(button).toHaveText('Sending…');
		await expect(button).toHaveText('Sent');
		await expect(form.getByRole('status')).toContainText('Sealed in this browser and sent.');
		await expect(button).toHaveText('Send');
		await form.getByRole('link', { name: 'See it in your inbox' }).click();
		await expect(page.getByRole('heading', { level: 1, name: 'Inbox' })).toBeVisible();

		for (const tab of [page, other]) {
			const card = inboxMessage(tab, 'Backup');
			await expect(card).toBeVisible();
			// Text, line break kept, never HTML.
			expect(await card.getByTestId('message-body').innerText()).toBe('nas-01 finished\nin 4 min, 12 GB');
			await expect(card.getByTestId('message-topic')).toHaveText('alerts');
			await expect(card.getByTestId('message-priority')).toHaveText('high');
		}

		await inboxMessage(other, 'Backup').getByRole('button', { name: 'Delete message: Backup' }).click();
		await other
			.getByRole('alertdialog', { name: 'Delete this message?' })
			.getByRole('button', { name: 'Delete message' })
			.click();
		for (const tab of [other, page]) await expect(inboxMessage(tab, 'Backup')).toHaveCount(0);
		await expect(other.getByRole('heading', { level: 2, name: /Messages/ })).toBeFocused();
	} finally {
		await other.close();
	}
});

test('a message delete asks first and spins in its confirm until done with a refusal shown there', async ({
	page,
	request
}) => {
	await signUp(page);
	await addTopic(page, 'alerts');
	const keys = await topicKeys(page, 'alerts');
	await openInbox(page);
	for (const title of ['First', 'Second', 'Third']) await publish(request, keys, { title, body: 'nas-01' });
	await expect(page.getByTestId('message')).toHaveCount(3);
	// Newest first: Third, Second, First.
	const second = inboxMessage(page, 'Second');
	const dialog = page.getByRole('alertdialog', { name: 'Delete this message?' });
	const confirm = dialog.getByRole('button', { name: 'Delete message' });
	const keep = dialog.getByRole('button', { name: 'Keep it' });

	// Keep it changes nothing.
	await second.getByRole('button', { name: 'Delete message: Second' }).click();
	await expect(dialog).toContainText('It leaves the server and every device, and can’t be opened again.');
	await keep.click();
	await expect(dialog).toBeHidden();
	await expect(page.getByTestId('message')).toHaveCount(3);

	// A refusal shows in the confirm, which stays open for another try.
	const route = /\/v1\/topics\/[^/]+\/messages\/[^/?]+$/;
	await page.route(route, (r) => r.abort('internetdisconnected'), { times: 1 });
	await second.getByRole('button', { name: 'Delete message: Second' }).click();
	await confirm.click();
	await expect(dialog.getByRole('alert')).not.toBeEmpty();
	await expect(dialog).toBeVisible();
	await expect(second).toBeVisible();

	// While it works only the confirm's button spins, Keep it and Escape do nothing, and the card stays as it was.
	let answer = (): void => undefined;
	const answered = new Promise<void>((resolve) => (answer = resolve));
	await page.route(route, async (r) => {
		await answered;
		await r.continue();
	});
	// Its spinner takes its icon's place, so it keeps its size (design/LANGUAGE.md, Busy). Only its size: the dialog moves up as the
	// refusal above clears.
	const size = async () => {
		const box = await confirm.boundingBox();
		return { width: box?.width, height: box?.height };
	};
	const before = await size();
	await confirm.click();
	await expect(confirm).toHaveAttribute('aria-busy', 'true');
	await expect(confirm.locator('svg[class*="animate-spin"]')).toHaveCount(1);
	expect(await size()).toEqual(before);
	await expect(dialog.getByRole('alert')).toHaveCount(0);
	await expect(keep).toBeDisabled();
	await page.keyboard.press('Escape');
	await expect(dialog).toBeVisible();
	await expect(second).toBeVisible();
	await expect(second.getByRole('button', { name: 'Delete message: Second' })).not.toHaveAttribute('aria-busy', 'true');
	answer();

	// Done: the confirm closes, the card goes and focus moves to the card that took its place.
	await expect(dialog).toBeHidden();
	await expect(second).toHaveCount(0);
	await expect(inboxMessage(page, 'First')).toBeFocused();
	await page.unroute(route);
});

test('a message deleted elsewhere closes its open confirm', async ({ page, request }) => {
	const { email } = await signUp(page);
	await addTopic(page, 'alerts');
	const keys = await topicKeys(page, 'alerts');
	await openInbox(page);
	await expect(page.getByTestId('live-status')).toHaveText('Live');
	const doomed = await publish(request, keys, { title: 'Doomed', body: 'nas-01' });
	const card = inboxMessage(page, 'Doomed');
	await card.getByRole('button', { name: 'Delete message: Doomed' }).click();
	const dialog = page.getByRole('alertdialog', { name: 'Delete this message?' });
	await expect(dialog).toBeVisible();
	const deleted = await request.delete(`/v1/topics/${keys.topicId}/messages/${doomed.id}`, {
		headers: { authorization: `Bearer ${await accountToken(request, email)}` }
	});
	expect(deleted.status()).toBe(204);
	await expect(card).toHaveCount(0);
	await expect(dialog).toBeHidden();
});

test('an inbox with no topics sends you to the new topic field', async ({ page }) => {
	await signUp(page);
	await expect(page.getByTestId('inbox-empty')).toBeVisible();
	await page.getByRole('link', { name: 'Add a topic' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Topics' })).toBeVisible();
	await expect(page.getByLabel('New topic')).toBeFocused();
});

test('the inbox link counts what arrived while you were elsewhere until you open it', async ({ page, request }) => {
	await signUp(page);
	await addTopic(page, 'alerts');
	const keys = await topicKeys(page, 'alerts');
	await publish(request, keys, { body: 'stored before' });
	await openInbox(page);
	await expect(inboxMessage(page, 'stored before')).toBeVisible();
	const badge = page.getByTestId('inbox-badge');
	await expect(badge).toHaveCount(0);

	// Sent from the topics page: the inbox isn't open, so its link says so.
	const form = await openSendForm(page, 'alerts');
	await form.getByLabel('Message', { exact: true }).fill('new one');
	await form.locator('button[type=submit]').click();
	await expect(badge).toHaveText('1 new');
	await publish(request, keys, { body: 'another' });
	await expect(badge).toHaveText('2 new');
	await expect(page.getByRole('link', { name: 'Inbox 2 new' })).toBeVisible();

	await page.getByRole('navigation', { name: 'App' }).getByRole('link', { name: /Inbox/ }).click();
	await expect(inboxMessage(page, 'another')).toBeVisible();
	await expect(badge).toHaveCount(0);
	// While it's open, what arrives is read as it comes.
	await publish(request, keys, { body: 'while looking' });
	await expect(inboxMessage(page, 'while looking')).toBeVisible();
	await expect(badge).toHaveCount(0);
});

test('an empty inbox shows how to read it in a terminal starting with signing in', async ({ page }) => {
	await signUp(page);
	await addTopic(page, 'alerts');
	await addTopic(page, 'nas box');
	await openInbox(page);
	await expect(page.getByTestId('inbox-empty')).toBeVisible();
	const panel = page.getByRole('region', { name: 'Read in a terminal' });
	await expect(panel).toBeVisible();
	// This server isn't whsp.dev, so the login line names it.
	await expect(panel.locator('code').first()).toHaveText(`$ whsp login --server ${new URL(page.url()).origin}`);
	await expect(panel.getByTestId('cli-topic')).toHaveText([
		/\$ whsp sub alerts\s*none yet/,
		/\$ whsp sub 'nas box'\s*none yet/
	]);
});

test('links in a message open only http and https and the rest is shown as text', async ({ page, request }) => {
	await signUp(page);
	await addTopic(page, 'alerts');
	const keys = await topicKeys(page, 'alerts');
	await openInbox(page);
	await publish(request, keys, {
		title: 'Links',
		body: '<b>not bold</b> <img src=x onerror=alert(1)>',
		tags: ['ci', 'nas'],
		click_url: 'javascript:alert(1)',
		actions: [
			{ label: 'Logs', url: 'https://ci.example.com/build/1' },
			{ label: 'Trap', url: 'data:text/html,<script>alert(1)</script>' }
		]
	});
	const card = inboxMessage(page, 'Links');
	await expect(card).toBeVisible();
	await expect(card.getByTestId('message-body')).toHaveText('<b>not bold</b> <img src=x onerror=alert(1)>');
	await expect(card.locator('b, img')).toHaveCount(0);
	await expect(card.getByRole('listitem')).toHaveText(['#ci', '#nas']);

	const links = card.getByRole('link');
	await expect(links).toHaveCount(1);
	await expect(links.first()).toHaveAttribute('href', 'https://ci.example.com/build/1');
	await expect(links.first()).toHaveAttribute('rel', 'noopener noreferrer');
	await expect(links.first()).toHaveAttribute('target', '_blank');
	await expect(card.getByTestId('unsafe-link')).toHaveText(['javascript:alert(1)', /Trap: data:text\/html/]);
});

test('a message pushed out by the topic cap leaves the inbox', async ({ page, request, isMobile, browserName }) => {
	test.skip(
		isMobile || browserName !== 'chromium',
		'The relay pushes the message out; one browser is enough to see it go'
	);
	test.setTimeout(120_000);
	await signUp(page);
	await addTopic(page, 'alerts');
	const keys = await topicKeys(page, 'alerts');
	await openInbox(page);
	await publish(request, keys, { body: 'the oldest' });
	await expect(inboxMessage(page, 'the oldest')).toBeVisible();

	// 200 more fill the topic's cap and push the oldest out. Each posts as its own address: publishing is limited per address.
	for (let i = 0; i < 200; i++)
		await publish(request, keys, { body: `n${i}` }, `10.200.${Math.floor(i / 250)}.${(i % 250) + 1}`);
	await expect(page.getByTestId('message-count')).toHaveText('200');
	// Each arrived live and was opened alone. At the end of the list the oldest left is n0; the one pushed out is gone.
	await expect(async () => {
		await scrollToEnd(page);
		await expect(inboxMessage(page, 'n0')).toBeVisible({ timeout: 1_000 });
	}).toPass();
	await expect(page.getByTestId('history-end')).toBeVisible();
	await expect(inboxMessage(page, 'the oldest')).toHaveCount(0);
});

test('a dropped connection says it is reconnecting then reloads what changed meanwhile', async ({ page, request }) => {
	const live = await controlLiveSocket(page);

	const { email } = await signUp(page);
	await addTopic(page, 'alerts');
	const keys = await topicKeys(page, 'alerts');
	await openInbox(page);
	const doomed = await publish(request, keys, { body: 'deleted while offline' });
	await publish(request, keys, { body: 'kept' });
	await expect(inboxMessage(page, 'deleted while offline')).toBeVisible();

	await live.drop();
	await expect(page.getByTestId('live-status')).toHaveText('Reconnecting…');
	await expect(page.getByText('The connection dropped.')).toBeVisible();

	const token = await accountToken(request, email);
	const deleted = await request.delete(`/v1/topics/${keys.topicId}/messages/${doomed.id}`, {
		headers: { authorization: `Bearer ${token}` }
	});
	expect(deleted.status()).toBe(204);
	await publish(request, keys, { body: 'sent while offline' });
	// Nothing changes on screen while it's down: no flicker, and nothing decided here.
	await expect(inboxMessage(page, 'deleted while offline')).toBeVisible();

	live.restore();
	await page.getByRole('button', { name: 'Retry now' }).click();
	await expect(page.getByTestId('live-status')).toHaveText('Live');
	await expect(inboxMessage(page, 'sent while offline')).toBeVisible();
	await expect(inboxMessage(page, 'kept')).toBeVisible();
	await expect(inboxMessage(page, 'deleted while offline')).toHaveCount(0);
});

test('a connection that goes quiet without closing is found by the heartbeat and reconnected', async ({
	page,
	request
}) => {
	await page.clock.install();
	// Between the page and the relay: once silent, nothing passes either way but neither end closes, as when a proxy drops a
	// connection quietly or a laptop wakes on another network.
	let silent = false;
	await page.routeWebSocket(/\/v1\/account\/ws$/, (ws) => {
		const server = ws.connectToServer();
		ws.onMessage((frame) => {
			if (!silent) server.send(frame);
		});
		server.onMessage((frame) => {
			if (!silent) ws.send(frame);
		});
	});

	await signUp(page);
	await addTopic(page, 'alerts');
	const keys = await topicKeys(page, 'alerts');
	await openInbox(page);
	await expect(page.getByTestId('live-status')).toHaveText('Live');

	silent = true;
	await publish(request, keys, { body: 'sent while it was quiet' });
	// The heartbeat counts from when the socket opened, before this, so one long run would also cover the reconnect that follows
	// within a second (the route lets a new socket open even while silent) and the status would be live again. The clock goes in
	// half seconds instead, shorter than any reconnect's wait, until the status says it's reconnecting.
	const status = page.getByTestId('live-status');
	await expect
		.poll(
			async () => {
				await page.clock.runFor(500);
				return status.getAttribute('data-status');
			},
			{ intervals: [0], timeout: 30_000 }
		)
		.toBe('reconnecting');
	// It says so once it has been down for a second (LIVE_GRACE_MS); still silent, so the redial it makes meanwhile stays down.
	await page.clock.runFor(1_000);
	await expect(status).toHaveText('Reconnecting…');

	silent = false;
	await page.clock.runFor(2_000);
	await expect(page.getByTestId('live-status')).toHaveText('Live');
	await expect(inboxMessage(page, 'sent while it was quiet')).toBeVisible();
});

test('recovering the account on another device signs this tab out at once', async ({ browser, page }) => {
	const { email, recoveryKey } = await signUp(page);
	await addTopic(page, 'alerts');
	await openInbox(page);
	await expect(page.getByTestId('live-status')).toHaveText('Live');

	// Recovery revokes every session; the relay closes this tab's live connection, which locks it with nothing asked of it.
	const octet = () => Math.floor(Math.random() * 254) + 1;
	const other = await browser.newPage({
		baseURL: page.url(),
		extraHTTPHeaders: { 'x-forwarded-for': `10.${octet()}.${octet()}.${octet()}` }
	});
	try {
		await other.goto('/app/sign-in');
		await expect(other.getByRole('heading', { level: 1, name: 'Sign in' })).toBeVisible();
		await other.getByRole('link', { name: 'Forgot password?' }).click();
		await expect(other.getByRole('heading', { level: 1, name: 'Recover your account' })).toBeVisible();
		await other.getByLabel('Email').fill(email);
		await other.getByLabel('Recovery key').fill(recoveryKey);
		await other.getByRole('button', { name: 'Check recovery key' }).click();
		await expect(other.getByRole('heading', { level: 1, name: 'Choose a new password' })).toBeVisible();
		await other.getByLabel('New password', { exact: true }).fill(`${PASSWORD} again`);
		await other.getByRole('button', { name: 'Set new password' }).click();
		await expect(other.getByRole('heading', { level: 1, name: 'Save your new recovery key' })).toBeVisible();
	} finally {
		await other.close();
	}
	await expect(page.getByText('Your session ended on the server')).toBeVisible();
	await expect(page.getByRole('heading', { level: 1, name: 'Inbox' })).toHaveCount(0);
});

test('muted topics are left out of all and stay pickable in the filter', async ({ page, request }) => {
	await signUp(page);
	await addTopic(page, 'alerts');
	await addTopic(page, 'backups');
	const alerts = await topicKeys(page, 'alerts');
	const backups = await topicKeys(page, 'backups');
	await publish(request, alerts, { body: 'from alerts' });
	await publish(request, backups, { body: 'from backups' });
	await openInbox(page);
	await expect(page.getByTestId('message-count')).toHaveText('2');

	// With messages, the terminal steps fold to one line; open, each unmuted topic is a line of its own with what it holds.
	const panel = page.getByTestId('cli-panel');
	const rows = panel.getByTestId('cli-topic');
	await expect(rows.first()).toBeHidden();
	await panel.locator('summary').click();
	await expect(rows).toHaveCount(2);
	await expect(rows.nth(0)).toContainText('$ whsp sub alerts');
	await expect(rows.nth(1)).toContainText('$ whsp sub backups');
	await expect(panel.getByTestId('cli-topic-count')).toHaveText(['1 message', '1 message']);
	await expect(panel.getByRole('button', { name: 'Copy whsp sub for backups' })).toBeVisible();

	await page.getByLabel('Filter by topic').selectOption({ label: 'backups' });
	await expect(page.getByTestId('message')).toHaveCount(1);
	await expect(inboxMessage(page, 'from backups')).toBeVisible();
	await expect(rows.nth(0)).toHaveAttribute('data-dim', 'true');
	await expect(rows.nth(1)).toHaveAttribute('data-dim', 'false');

	await page.getByRole('navigation', { name: 'App' }).getByRole('link', { name: 'Topics' }).click();
	await page.getByRole('button', { name: 'Mute backups' }).click();
	await expect(page.getByRole('button', { name: 'Mute backups' })).toHaveAttribute('aria-pressed', 'true');
	await openInbox(page);
	await expect(page.getByTestId('message')).toHaveCount(1);
	await expect(inboxMessage(page, 'from alerts')).toBeVisible();
	await panel.locator('summary').click();
	await expect(rows).toHaveCount(1);
	await expect(panel).toContainText('The muted topic stays out of whsp sub');

	// The muted topic is still in the filter, after the others, under its own heading.
	const filter = page.getByLabel('Filter by topic');
	await expect(filter.locator('option')).toHaveText(['All unmuted', 'alerts', 'backups']);
	await expect(filter.locator('optgroup[label="Muted"] option')).toHaveText(['backups']);
	await expect(page.getByTestId('muted-note')).toBeHidden();
});

test('a muted topic picked shows its messages under a note that unmutes it', async ({ page, request }) => {
	await signUp(page);
	await addTopic(page, 'alerts');
	await addTopic(page, 'backups');
	const backups = await topicKeys(page, 'backups');
	await publish(request, backups, { body: 'from backups' });
	await page.getByRole('button', { name: 'Mute backups' }).click();
	await expect(page.getByRole('button', { name: 'Mute backups' })).toHaveAttribute('aria-pressed', 'true');
	await openInbox(page);
	await expect(page.getByTestId('message')).toHaveCount(0);

	const filter = page.getByLabel('Filter by topic');
	await filter.selectOption({ label: 'backups' });
	await expect(inboxMessage(page, 'from backups')).toBeVisible();
	const note = page.getByTestId('muted-note');
	await expect(note).toContainText('Muted: no notifications, and its messages show only when you pick it.');
	await expect(page.getByTestId('topic-filter-icon')).toBeVisible();

	// Unmuting keeps the topic picked: the note goes and the topic moves up among the others.
	await note.getByRole('button', { name: 'Unmute' }).click();
	await expect(note).toBeHidden();
	await expect(filter).toHaveValue(backups.topicId);
	await expect(inboxMessage(page, 'from backups')).toBeVisible();
	await expect(filter.locator('optgroup')).toHaveCount(0);
	await expect(page.getByTestId('topic-filter-icon')).toBeHidden();
});

test('the inbox fits a phone screen without sideways scrolling', async ({ page, request, isMobile }) => {
	test.skip(!isMobile, 'The phone project checks the narrow layout');
	await signUp(page);
	await addTopic(page, 'a-topic-with-a-rather-long-name-for-a-phone');
	const keys = await topicKeys(page, 'a-topic-with-a-rather-long-name-for-a-phone');
	await openInbox(page);
	await publish(request, keys, {
		title: 'A title long enough to wrap across more than one line on a phone screen',
		body: `one-unbroken-word-${'x'.repeat(200)}`,
		click_url: `https://example.com/${'path/'.repeat(40)}`,
		tags: ['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h']
	});
	await expect(page.getByTestId('message')).toHaveCount(1);
	await page.getByTestId('cli-panel').locator('summary').click();
	const overflow = () =>
		page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
	expect(await overflow(), 'inbox').toBeLessThanOrEqual(0);
	const form = await openSendForm(page, 'a-topic-with-a-rather-long-name-for-a-phone');
	await form.locator('summary').click();
	expect(await overflow(), 'topic with its send form').toBeLessThanOrEqual(0);
});

test.describe('with the real cli', () => {
	test.skip(
		({ browserName, isMobile }) => browserName !== 'chromium' || isMobile,
		'The CLI does not depend on the browser: desktop Chromium is enough'
	);
	test.skip(!CLI_RUNS_HERE, 'The CLI these tests build is the macOS arm64 release binary');

	test('a message published with whsp pub appears live', async ({ page }) => {
		await signUp(page);
		await addTopic(page, 'alerts');
		const configDir = mkdtempSync(join(tmpdir(), 'whsp-cli-e2e-'));
		const login = startCli(['login', '--server', APP_URL, '--name', 'build-box', '--no-browser'], configDir);
		try {
			await page.goto(await login.line(/^\s+(http:\/\/\S+\/app\/pair\?code=\S+#pub=\S+)$/));
			await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
			await page.getByRole('button', { name: 'Unlock' }).click();
			await page.getByRole('button', { name: 'Approve sign-in' }).click();
			expect((await login.done).code).toBe(0);
			await page.getByRole('link', { name: 'Back to your inbox' }).click();
			await expect(page.getByTestId('live-status')).toHaveText('Live');

			const published = await runCli(
				[
					'pub',
					'alerts',
					'--title',
					'Deploy',
					'--priority',
					'max',
					'--tag',
					'ci',
					'--ttl',
					'12h',
					'Release v1.0 is live'
				],
				configDir
			);
			expect(published.code, published.stderr).toBe(0);
			const card = inboxMessage(page, 'Deploy');
			await expect(card).toBeVisible();
			await expect(card.getByTestId('message-body')).toHaveText('Release v1.0 is live');
			await expect(card.getByTestId('message-priority')).toHaveText('max');
			await expect(card.getByRole('listitem')).toHaveText(['#ci']);

			// The CLI reads the same message, and a delete from the page empties it for the CLI too.
			const read = await runCli(['sub', 'alerts', '--once', '--json'], configDir);
			expect(read.stdout).toContain('"body":"Release v1.0 is live"');
			await card.getByRole('button', { name: 'Delete message: Deploy' }).click();
			await page.getByRole('alertdialog').getByRole('button', { name: 'Delete message' }).click();
			await expect(card).toHaveCount(0);
			expect((await runCli(['sub', 'alerts', '--once'], configDir)).stdout).toBe('');
		} finally {
			login.kill();
			rmSync(configDir, { recursive: true, force: true });
		}
	});
});
