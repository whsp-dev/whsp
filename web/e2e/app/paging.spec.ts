import type { Page } from '@playwright/test';
import {
	accountToken,
	addTopic,
	expect,
	inboxMessage,
	newDevice,
	openInbox,
	publish,
	publishMany,
	scrollToEnd,
	signUp,
	test,
	topicKeys,
	unlock
} from './fixtures';

// The inbox a page at a time against the real whsp-server (docs/MOBILE.md, decision 10): a reload opens the cache and fetches
// only what changed; a new device fetches the newest page, not the whole history; older pages come as the reader scrolls, or from
// the keyboard; filters page through the server's; search runs here and carries on to the end.

/** Every history page the page asks for, as the query it sent. */
function historyRequests(page: Page): URLSearchParams[] {
	const asked: URLSearchParams[] = [];
	page.on('request', (request) => {
		const url = new URL(request.url());
		if (url.pathname === '/v1/account/messages') asked.push(url.searchParams);
	});
	return asked;
}

/** Every frame the page sends on the account socket, passed on to the server. */
async function sentFrames(page: Page): Promise<Record<string, unknown>[]> {
	const frames: Record<string, unknown>[] = [];
	await page.routeWebSocket(/\/v1\/account\/ws$/, (ws) => {
		const server = ws.connectToServer();
		ws.onMessage((frame) => {
			frames.push(JSON.parse(String(frame)) as Record<string, unknown>);
			server.send(frame);
		});
		server.onMessage((frame) => ws.send(frame));
	});
	return frames;
}

/** An account with two topics holding [count] messages `n0` (oldest) to `n<count - 1>`, alternating, every tenth tagged. */
async function seeded(page: Page, request: Parameters<typeof publishMany>[0], count: number) {
	const { email } = await signUp(page);
	await addTopic(page, 'alerts');
	await addTopic(page, 'backups');
	const alerts = await topicKeys(page, 'alerts');
	const backups = await topicKeys(page, 'backups');
	await publishMany(request, [alerts, backups], count, (i) => ({
		body: `n${String(i)}`,
		tags: i % 10 === 0 ? ['tenth'] : [],
		priority: i % 4 === 0 ? 5 : 3
	}));
	return { email };
}

test('a reload opens the cache and fetches only what changed while it was closed', async ({ page, request }) => {
	const asked = historyRequests(page);
	const { email } = await signUp(page);
	await addTopic(page, 'alerts');
	const keys = await topicKeys(page, 'alerts');
	// The first load, with nothing cached, asked for the newest page and its cursor once.
	expect(asked.map((q) => q.toString())).toEqual(['limit=50']);
	await publish(request, keys, { body: 'kept' });
	const doomed = await publish(request, keys, { body: 'deleted while closed' });
	await openInbox(page);
	await expect(inboxMessage(page, 'deleted while closed')).toBeVisible();

	const frames = await sentFrames(page);
	await page.reload();
	const token = await accountToken(request, email);
	const deleted = await request.delete(`/v1/topics/${keys.topicId}/messages/${doomed.id}`, {
		headers: { authorization: `Bearer ${token}` }
	});
	expect(deleted.status()).toBe(204);
	await publish(request, keys, { body: 'sent while closed' });

	await unlock(page, 'inbox');
	await expect(inboxMessage(page, 'sent while closed')).toBeVisible();
	await expect(inboxMessage(page, 'kept')).toBeVisible();
	await expect(inboxMessage(page, 'deleted while closed')).toHaveCount(0);
	// No history page: the cache had it, and the socket replayed what changed since its cursor.
	expect(asked).toHaveLength(1);
	expect(frames.filter((f) => f.type === 'subscribe')).toEqual([
		{ type: 'subscribe', token: expect.any(String), since: 2, client: expect.stringMatching(/^web\//) }
	]);
});

test('a new device loads the newest page and older ones as the list scrolls to the end', async ({
	browser,
	page,
	request
}) => {
	test.setTimeout(120_000);
	const { email } = await seeded(page, request, 120);
	const device = await newDevice(browser, email);
	const other = device.page;
	try {
		const asked = historyRequests(other);
		await openInbox(other);
		await expect(other.getByTestId('message-count')).toHaveText('50+');
		await expect(inboxMessage(other, 'n119')).toBeVisible();

		// Scrolled into view, the button presses itself.
		await scrollToEnd(other);
		await expect(other.getByTestId('message-count')).toHaveText('100+');
		expect(asked.at(-1)?.get('before')).toBe('71');
		await expect(other.getByRole('status').filter({ hasText: 'older messages added' })).toHaveText(
			'50 older messages added.'
		);
		await scrollToEnd(other);
		await expect(other.getByTestId('message-count')).toHaveText('120');
		await expect(other.getByTestId('history-end')).toHaveText(/No older messages/);
		await expect(other.getByTestId('load-older')).toHaveCount(0);
		await expect(inboxMessage(other, 'n0')).toBeVisible();

		// The newest page, far above now, has let its plaintext go, and comes back when scrolled to.
		await expect(other.getByTestId('released-page').first()).toBeAttached();
		await expect(inboxMessage(other, 'n119')).toHaveCount(0);
		await other.evaluate(() => window.scrollTo(0, 0));
		await expect(inboxMessage(other, 'n119')).toBeVisible();
	} finally {
		await device.close();
	}
});

test('the load older button works from the keyboard and retries a page that failed', async ({
	browser,
	browserName,
	page,
	request
}) => {
	test.setTimeout(120_000);
	const { email } = await seeded(page, request, 110);
	const device = await newDevice(browser, email);
	const other = device.page;
	try {
		await openInbox(other);
		await expect(other.getByTestId('message-count')).toHaveText('50+');

		// The next page fails once: it says so, and doesn't press itself again until pressed.
		await other.route(/\/v1\/account\/messages\?.*before=/, (route) => route.abort(), { times: 1 });
		const button = other.getByRole('button', { name: 'Load older messages' });
		if (browserName === 'webkit') {
			// Safari on a Mac doesn't Tab to buttons unless full keyboard access is on (as in keyboard.spec.ts).
			await button.focus();
		} else {
			const last = other.getByTestId('message').last();
			await last.getByRole('button', { name: /^Delete message/ }).focus();
			await other.keyboard.press('Tab');
		}
		await expect(button).toBeFocused();
		await expect(other.getByText('Older messages couldn’t be loaded.')).toBeVisible();
		await expect(other.getByTestId('message-count')).toHaveText('50+');

		await other.keyboard.press('Enter');
		await expect(other.getByTestId('message-count')).toHaveText('100+');
		await expect(other.getByText('Older messages couldn’t be loaded.')).toHaveCount(0);
		await expect(button).toBeFocused();
		await other.keyboard.press('Enter');
		await expect(other.getByTestId('message-count')).toHaveText('110');
		// The button gives way to the end of the history, which takes the focus.
		await expect(other.getByTestId('history-end')).toBeFocused();
	} finally {
		await device.close();
	}
});

test('topic and priority filters page through the server’s filters', async ({ browser, page, request }) => {
	test.setTimeout(120_000);
	const { email } = await seeded(page, request, 120);
	const device = await newDevice(browser, email);
	const other = device.page;
	try {
		const asked = historyRequests(other);
		await openInbox(other);
		await expect(other.getByTestId('message-count')).toHaveText('50+');

		// Max priority: every fourth. 13 are in the newest page; the server sends the rest, older, filtered.
		await other.getByLabel('Priority').selectOption({ label: 'max only' });
		await expect(other.getByTestId('message-count')).toHaveText('30');
		expect(asked.some((q) => q.get('min_priority') === '5')).toBe(true);
		await expect(other.getByTestId('message').first()).toHaveAttribute('data-priority', '5');

		await other.getByLabel('Priority').selectOption({ label: 'Any' });
		await other.getByLabel('Filter by topic').selectOption({ label: 'backups' });
		await expect(inboxMessage(other, 'n119')).toBeVisible();
		await expect(inboxMessage(other, 'n118')).toHaveCount(0);
		await scrollToEnd(other);
		await expect(other.getByTestId('message-count')).toHaveText('60');
		expect(asked.some((q) => q.get('topic') !== null)).toBe(true);
	} finally {
		await device.close();
	}
});

test('a search shows the loaded matches and carries on through older pages to the end', async ({
	browser,
	page,
	request
}) => {
	test.setTimeout(120_000);
	const { email } = await seeded(page, request, 120);
	const device = await newDevice(browser, email);
	const other = device.page;
	try {
		await openInbox(other);
		await expect(other.getByTestId('message-count')).toHaveText('50+');
		await other.getByLabel('Search messages').fill('#tenth');
		await expect(inboxMessage(other, 'n110')).toBeVisible();
		await expect(other.getByTestId('search-progress')).toHaveText(
			'12 matches in 120 messages: every message the server holds.'
		);
		await expect(other.getByTestId('message')).toHaveCount(12);
		await expect(inboxMessage(other, 'n0')).toBeVisible();

		await other.getByLabel('Search messages').fill('nothing like it');
		await expect(other.getByTestId('inbox-empty')).toContainText('No messages match “nothing like it”.');

		// Cleared, the list is the list again, with every page it read.
		await other.getByLabel('Search messages').fill('');
		await expect(other.getByTestId('message-count')).toHaveText('120');
		await expect(other.getByTestId('history-end')).toBeAttached();
	} finally {
		await device.close();
	}
});
