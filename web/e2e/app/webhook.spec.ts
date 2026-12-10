import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import type { Page } from '@playwright/test';
import { m } from '../../src/lib/paraglide/messages';
import {
	dropWebhookTokens,
	expect,
	inboxMessage,
	openInbox,
	openTopics,
	signUp,
	test,
	topic,
	unlock
} from './fixtures';

// Webhook topics in the app: the add form's choice of how a topic receives messages, the card's Webhook URL with New URL, and
// the ways to post to it, against the real whsp-server (which allows webhooks by default).

const HIDDEN = '••••';

/** Adds [name] as a webhook topic from the form, the way a person picks it. */
async function addWebhookTopic(page: Page, name: string): Promise<void> {
	await openTopics(page);
	await page.getByLabel('New topic').fill(name);
	await page.getByRole('radio', { name: /^Webhook/ }).check();
	await page.getByRole('button', { name: 'Add topic' }).click();
	await expect(topic(page, name)).toBeVisible();
}

/** The topic's webhook URL, revealed on its card. */
async function revealedUrl(page: Page, name: string): Promise<string> {
	const card = topic(page, name);
	const reveal = card.getByRole('button', { name: `Reveal webhook URL of ${name}` });
	if (await reveal.isVisible()) await reveal.click();
	const url = (await card.getByTestId('webhook-url').innerText()).trim();
	expect(url).toMatch(/\/v1\/hook\/whsp_hook_[A-Za-z0-9_-]+$/);
	return url;
}

test('the form offers both ways with sealed picked and says the choice is fixed', async ({ page }) => {
	await signUp(page);
	await openTopics(page);
	const ways = page.getByRole('group', { name: 'How it receives messages' });
	await expect(ways).toBeVisible();
	await expect(ways).toHaveAccessibleDescription(m.topics_kind_fixed());
	// Each card is named by its label alone, and its sentence describes it.
	const sealedWay = ways.getByRole('radio', { name: 'Sealed', exact: true });
	await expect(sealedWay).toBeChecked();
	await expect(sealedWay).toHaveAccessibleDescription(/^Send with whsp pub/);
	await expect(ways.getByRole('radio', { name: 'Webhook', exact: true })).not.toBeChecked();

	// A topic added without touching the choice is sealed, as before.
	await page.getByLabel('New topic').fill('backups');
	await page.getByRole('button', { name: 'Add topic' }).click();
	const backups = topic(page, 'backups');
	await expect(backups.getByTestId('topic-kind')).toHaveText('sealed');
	await expect(backups.getByTestId('topic-kind')).toHaveAttribute('title', m.topic_kind_fixed_hint());
	await expect(backups.getByTestId('publish-key')).toBeVisible();
	await expect(backups.getByTestId('webhook-url')).toHaveCount(0);
	await expect(backups.getByRole('tab', { name: 'Terminal' })).toHaveAttribute('aria-selected', 'true');
});

test('the way is picked from the keyboard', async ({ page }) => {
	await signUp(page);
	await openTopics(page);
	await page.getByLabel('New topic').fill('front-door');
	const sealed = page.getByRole('radio', { name: /^Sealed/ });
	await sealed.focus();
	await page.keyboard.press('ArrowRight');
	await expect(page.getByRole('radio', { name: /^Webhook/ })).toBeChecked();
	await expect(page.getByRole('radio', { name: /^Webhook/ })).toBeFocused();
	await page.getByLabel('New topic').press('Enter');
	await expect(topic(page, 'front-door').getByTestId('topic-kind')).toHaveText('webhook');

	// The form goes back to sealed for the next topic.
	await expect(sealed).toBeChecked();
});

test('a webhook topic shows its url masked and takes a post at it', async ({ page, request }) => {
	await signUp(page);
	await addWebhookTopic(page, 'front-door');
	const card = topic(page, 'front-door');
	await expect(card.getByTestId('topic-kind')).toHaveText('webhook');
	await expect(card.getByTestId('publish-key')).toHaveCount(0);
	await expect(card.getByTestId('webhook-url')).toContainText(HIDDEN);
	await expect(card.getByTestId('webhook-curl')).toContainText(HIDDEN);
	// A screen reader hears "URL hidden", not the dots, wherever the URL is concealed.
	for (const where of ['webhook-url', 'webhook-curl', 'webhook-home-assistant'])
		await expect(card.getByTestId(where).getByText('URL hidden', { exact: true })).toHaveClass(/sr-only/);

	const url = await revealedUrl(page, 'front-door');
	await expect(card.getByRole('button', { name: 'Hide webhook URL of front-door' })).toBeVisible();
	await expect(card.getByTestId('webhook-curl')).toContainText(url);
	await expect(card.getByTestId('webhook-curl')).not.toContainText('URL hidden');

	const posted = await request.post(url, { data: { title: 'Door', body: 'Someone is at the door.' } });
	expect(posted.status()).toBe(200);
	await openInbox(page);
	await expect(inboxMessage(page, 'Door')).toContainText('Someone is at the door.');

	// Plain text is the body alone; anything else is refused with what to fix.
	const text = await request.post(url, { data: 'The door opened.', headers: { 'content-type': 'text/plain' } });
	expect(text.status()).toBe(200);
	const refused = await request.post(url, { data: { priority: 4 } });
	expect(refused.status()).toBe(400);
	expect(((await refused.json()) as { error: string }).error).toBe('bad_payload');
});

test('new url asks first then makes a new one and the old one stops working', async ({ page, request }) => {
	await signUp(page);
	await addWebhookTopic(page, 'front-door');
	const before = await revealedUrl(page, 'front-door');
	const card = topic(page, 'front-door');
	// The old URL stops at once, so New URL asks first; keeping it changes nothing.
	// From the keyboard, so focus starts on New URL in every browser (WebKit doesn't focus a clicked button), and goes back to it
	// when the dialog closes, either way.
	const newUrl = card.getByRole('button', { name: 'New URL' });
	await newUrl.focus();
	await page.keyboard.press('Enter');
	const dialog = page.getByRole('alertdialog', { name: 'Make a new URL for “front-door”?' });
	await expect(dialog).toContainText(m.topic_webhook_new_url_text());
	await dialog.getByRole('button', { name: 'Keep this URL' }).click();
	await expect(dialog).toBeHidden();
	await expect(newUrl).toBeFocused();
	expect(await revealedUrl(page, 'front-door')).toBe(before);

	await newUrl.focus();
	await page.keyboard.press('Enter');
	await dialog.getByRole('button', { name: 'Make new URL' }).click();
	await expect(dialog).toBeHidden();
	await expect(newUrl).toBeFocused();
	await expect(card.getByRole('status').filter({ hasText: m.topic_webhook_new_url_done() })).toBeVisible();
	// Shown whole only while asked: the new URL starts hidden again.
	await expect(card.getByRole('button', { name: 'Reveal webhook URL of front-door' })).toBeVisible();
	const after = await revealedUrl(page, 'front-door');
	expect(after).not.toBe(before);

	expect((await request.post(before, { data: { body: 'old' } })).status()).toBe(404);
	expect((await request.post(after, { data: { body: 'new' } })).status()).toBe(200);
});

test('a webhook topic with no url offers no test from here', async ({ page, request }) => {
	const { email } = await signUp(page);
	await addWebhookTopic(page, 'front-door');
	await dropWebhookTokens(request, email);
	await page.reload();
	await unlock(page);

	const card = topic(page, 'front-door');
	await expect(card.getByText(m.topic_webhook_url_missing())).toBeVisible();
	await expect(card.getByRole('tab', { name: 'curl' })).toHaveAttribute('aria-selected', 'true');
	await expect(card.getByRole('tab', { name: 'Test from here' })).toHaveCount(0);
	await expect(card.getByText(m.send_intro_webhook({ name: 'front-door' }))).toHaveCount(0);
});

test('the send tabs show curl without a content type home assistant and a test from here', async ({ page }) => {
	await signUp(page);
	await addWebhookTopic(page, 'front-door');
	const card = topic(page, 'front-door');
	const url = await revealedUrl(page, 'front-door');

	await expect(card.getByRole('tab', { name: 'curl' })).toHaveAttribute('aria-selected', 'true');
	const curl = card.getByTestId('webhook-curl');
	await expect(curl).toContainText(`curl ${url}`);
	await expect(curl).toContainText('"priority": 4');
	await expect(curl).not.toContainText(/content-type/i);
	await expect(card.getByText(m.topic_webhook_shape_note())).toBeVisible();

	await card.getByRole('tab', { name: 'Home Assistant' }).click();
	const homeAssistant = card.getByTestId('webhook-home-assistant');
	await expect(homeAssistant).toContainText('rest_command:');
	await expect(homeAssistant).toContainText('whsp_front_door:');
	await expect(homeAssistant).toContainText(`url: "${url}"`);

	await card.getByRole('tab', { name: 'Test from here' }).click();
	await expect(card.getByText(m.send_intro_webhook({ name: 'front-door' }))).toBeVisible();
	await card.getByLabel('Title').fill('Test');
	await card.getByLabel('Message', { exact: true }).fill('Posted from the browser.');
	await card.getByRole('button', { name: /^Send/ }).click();
	await expect(
		card.getByRole('status').filter({ hasText: 'Posted to the webhook URL and sealed by the server.' })
	).toBeVisible();
	await openInbox(page);
	await expect(inboxMessage(page, 'Test')).toContainText('Posted from the browser.');
});

test('the ntfy tab gives the url as the server and a word as the topic and an ntfy post arrives', async ({
	page,
	request
}) => {
	await signUp(page);
	await addWebhookTopic(page, 'front-door');
	const card = topic(page, 'front-door');
	const url = await revealedUrl(page, 'front-door');

	await card.getByRole('tab', { name: 'ntfy' }).click();
	await expect(card.getByText(m.topic_webhook_ntfy_intro())).toBeVisible();
	await expect(card.getByTestId('webhook-ntfy-server')).toHaveText(url);
	const word = (await card.getByTestId('webhook-ntfy-topic').textContent())?.trim() ?? '';
	expect(word).toBe('whsp');

	// As an ntfy node posts it, given those two: server + "/" + topic, the text as the body and the rest in headers.
	const posted = await request.post(`${url}/${word}`, {
		data: 'Washer done.',
		headers: { 'content-type': 'text/plain', title: 'Laundry', priority: 'high', tags: 'washer' }
	});
	expect(posted.status()).toBe(200);
	await openInbox(page);
	await expect(inboxMessage(page, 'Laundry')).toContainText('Washer done.');
});

/** A case from the protocol's webhook cases, as the service sends it. */
function serviceCase(name: string): { headers: Record<string, string>; body: string } {
	const file = join(import.meta.dirname, '..', '..', '..', 'protocol', 'webhook-cases.json');
	const cases = (
		JSON.parse(readFileSync(file, 'utf8')) as {
			cases: { name: string; content_type: string; headers?: Record<string, string>; body: string }[];
		}
	).cases;
	const found = cases.find((c) => c.name === name);
	if (found === undefined) throw new Error(`no webhook case named ${name}`);
	return { headers: { 'content-type': found.content_type, ...found.headers }, body: found.body };
}

test('the service tab gives a url naming the service with its steps and a post from it arrives', async ({
	page,
	request
}) => {
	await signUp(page);
	await addWebhookTopic(page, 'repo');
	const card = topic(page, 'repo');
	await card.getByRole('tab', { name: 'Service' }).click();
	await expect(card.getByText(m.topic_service_intro())).toBeVisible();

	// Concealed, the URL still shows which service it names after the dots.
	const shown = card.getByTestId('webhook-service-url');
	await expect(shown).toContainText(HIDDEN);
	await expect(shown).toContainText('?template=github');
	const steps = card.getByTestId('webhook-service-steps').getByRole('listitem');
	await expect(steps).toHaveCount(3);
	const githubFirst = await steps.first().innerText();

	const service = card.getByRole('combobox', { name: 'Service' });
	await service.selectOption('grafana');
	await expect(shown).toContainText('?template=grafana');
	await expect(steps.first()).not.toHaveText(githubFirst);

	await service.selectOption('github');
	await card
		.getByRole('tabpanel', { name: 'Service' })
		.getByRole('button', { name: 'Reveal webhook URL of repo' })
		.click();
	const url = (await card.getByTestId('webhook-url').innerText()).trim();
	expect(url).toMatch(/\/v1\/hook\/whsp_hook_[A-Za-z0-9_-]+$/);
	await expect(shown).toHaveText(`${url}?template=github`);

	const sample = serviceCase('github pull request opened');
	const posted = await request.post(`${url}?template=github`, { data: sample.body, headers: sample.headers });
	expect(posted.status()).toBe(200);
	await openInbox(page);
	await expect(inboxMessage(page, 'Codertocat/Hello-World · #2 opened')).toContainText('Update the README');
});

test.describe('on a 375 px phone', () => {
	test.use({ viewport: { width: 375, height: 812 } });

	test('a webhook topic scrolls nothing sideways on any tab', async ({ page }) => {
		await signUp(page);
		await addWebhookTopic(page, 'front-door');
		await revealedUrl(page, 'front-door');
		const overflow = () => page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
		for (const name of ['curl', 'Home Assistant', 'ntfy', 'Service', 'Test from here']) {
			await topic(page, 'front-door').getByRole('tab', { name }).click();
			expect(await overflow(), name).toBeLessThanOrEqual(0);
		}
	});
});
