import AxeBuilder from '@axe-core/playwright';
import { test as base, expect, type APIRequestContext, type Page, type WebSocketRoute } from '@playwright/test';
import {
	decryptVaultJson,
	deriveMasterKeys,
	deriveTopicIdFromPublic,
	generatePairingKeyPair,
	openDeviceBundle,
	unwrapVaultDataKey,
	WhspProtocol,
	type DeviceBundlePayload,
	type PairingKeyPair
} from '../../src/lib/crypto';
import { encodeBase64Url } from '../../src/lib/crypto/base64url';
import { utf8 } from '../../src/lib/crypto/bytes';
import { gcmSeal } from '../../src/lib/crypto/primitives';
import { APP_URL } from '../ports';

// What the app's tests share: the real whsp-server as the base URL, a made-up client address per test, and a few steps.

export const PASSWORD = 'correct horse battery staple';

export const test = base.extend({
	baseURL: async ({}, use) => {
		await use(APP_URL);
	},
	// The server limits sign-ins and recoveries per client address, and trusts 127.0.0.1 to name the client (e2e/whsp-server.ts):
	// a made-up address for each test gives each its own budget, however many run in parallel.
	extraHTTPHeaders: async ({}, use) => {
		const octet = () => Math.floor(Math.random() * 254) + 1;
		await use({ 'x-forwarded-for': `10.${octet()}.${octet()}.${octet()}` });
	}
});

export { expect };

export function uniqueEmail(): string {
	return `ada-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}@example.com`;
}

/** Runs axe on what the page shows now, against WCAG 2.2 A and AA, and lists each violation with where it is. */
export async function axe(page: Page): Promise<string[]> {
	const results = await new AxeBuilder({ page })
		.withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
		.analyze();
	return results.violations.map(
		(v) => `${v.id}: ${v.help} (${v.nodes.map((n) => `${n.target.join(' ')}: ${n.failureSummary ?? ''}`).join(', ')})`
	);
}

/** Reads the recovery key off the page and types its end back, as a person who saved it does. */
export async function confirmRecoveryKey(page: Page): Promise<string> {
	const key = (await page.getByTestId('recovery-key').innerText()).trim();
	expect(key).toMatch(/^whsp_rec_[A-Za-z0-9_-]{43}$/);
	await page.getByLabel('Type the last 6 characters of the key').fill(key.slice(-6));
	await page.getByRole('button', { name: 'I’ve saved it: continue' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Inbox' })).toBeVisible();
	return key;
}

/** A new account, signed in and on its inbox, and its recovery key. */
export async function signUp(page: Page, email = uniqueEmail()): Promise<{ email: string; recoveryKey: string }> {
	await page.goto('/app/sign-up');
	await page.getByLabel('Email').fill(email);
	await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: 'Create account' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Save your recovery key' })).toBeVisible();
	return { email, recoveryKey: await confirmRecoveryKey(page) };
}

export async function signIn(page: Page, email: string, password: string): Promise<void> {
	await page.getByLabel('Email').fill(email);
	await page.getByLabel('Password', { exact: true }).fill(password);
	await page.getByRole('button', { name: 'Sign in' }).click();
}

/** Goes to the topics page through the app's own navigation: a page load would lock the vault. */
export async function openTopics(page: Page): Promise<void> {
	const heading = page.getByRole('heading', { level: 1, name: 'Topics' });
	if (await heading.isVisible()) return;
	await page.getByRole('navigation', { name: 'App' }).getByRole('link', { name: 'Topics' }).click();
	await expect(heading).toBeVisible();
}

/** Goes to the inbox the same way. */
export async function openInbox(page: Page): Promise<void> {
	const heading = page.getByRole('heading', { level: 1, name: 'Inbox' });
	if (await heading.isVisible()) return;
	await page.getByRole('navigation', { name: 'App' }).getByRole('link', { name: 'Inbox' }).click();
	await expect(heading).toBeVisible();
}

export async function addTopic(page: Page, name: string): Promise<void> {
	await openTopics(page);
	await page.getByLabel('New topic').fill(name);
	await page.getByRole('button', { name: 'Add topic' }).click();
	await expect(topic(page, name)).toBeVisible();
}

export function topic(page: Page, name: string) {
	return page.getByRole('article', { name });
}

export async function signOut(page: Page): Promise<void> {
	await page.getByRole('button', { name: 'Sign out' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Sign in' })).toBeVisible();
}

/** A `whsp login` in progress: the CLI's own key pair, the pairing the server made for it, and the link it prints. */
export interface CliLogin {
	cli: PairingKeyPair;
	pairingId: string;
	code: string;
	link: string;
}

/** What `whsp login` does before it prints the link, against the real server: a key pair of its own and a pairing for it. */
export async function startCliLogin(request: APIRequestContext, deviceName = 'build-box'): Promise<CliLogin> {
	const cli = await generatePairingKeyPair();
	const response = await request.post('/v1/auth/device/start', {
		data: { cli_public_key: cli.publicKey, device_name: deviceName }
	});
	expect(response.status()).toBe(201);
	const started = (await response.json()) as { pairing_id: string; user_code: string };
	return {
		cli,
		pairingId: started.pairing_id,
		code: started.user_code,
		link: `/app/pair?code=${started.user_code}#pub=${cli.publicKey}`
	};
}

/** The CLI's poll: the bundle, opened with its private key, once the browser approved; null while still pending. */
export async function collectBundle(request: APIRequestContext, login: CliLogin): Promise<DeviceBundlePayload | null> {
	const response = await request.get('/v1/auth/device/poll', {
		params: { pairing_id: login.pairingId, code: login.code }
	});
	expect(response.status()).toBe(200);
	// The server writes `sealed_bundle: null` while the pairing is pending.
	const body = (await response.json()) as { status: string; sealed_bundle?: string | null };
	if (body.sealed_bundle == null) return null;
	return openDeviceBundle(login.cli.privateKey, login.code, body.sealed_bundle);
}

/**
 * What a newer whsp does to [email]'s vault: writes it back as a newer format, `version` one past this app's, through the real
 * server. This app's crypto rightly refuses to encrypt such a vault, so the stand-in seals it with the AES-GCM step underneath.
 */
export async function upgradeVault(request: APIRequestContext, email: string): Promise<void> {
	const master = await deriveMasterKeys(email, PASSWORD);
	const login = await request.post('/v1/auth/login', { data: { email, auth_key: master.authKey } });
	expect(login.status()).toBe(200);
	const session = (await login.json()) as {
		token: string;
		vault: { revision: number; encrypted_vault: string; password_wrapped_key: string };
	};
	const key = await unwrapVaultDataKey(master.passwordUnlockKey, session.vault.password_wrapped_key, 'password');
	const vault = {
		...(await decryptVaultJson(key, session.vault.encrypted_vault)),
		version: WhspProtocol.VAULT_VERSION + 1
	};
	const sealed = await gcmSeal(key, utf8(JSON.stringify(vault)), utf8('whsp-vault-v1'));
	const headers = { authorization: `Bearer ${session.token}` };
	const put = await request.put('/v1/account/vault', {
		headers,
		data: { expected_revision: session.vault.revision, encrypted_vault: encodeBase64Url(sealed) }
	});
	expect(put.status()).toBe(200);
	await request.post('/v1/auth/logout', { headers });
}

/** A token for [email]'s account, as another device of its own would hold: for what a test does outside the page. */
export async function accountToken(request: APIRequestContext, email: string): Promise<string> {
	const master = await deriveMasterKeys(email, PASSWORD);
	const login = await request.post('/v1/auth/login', { data: { email, auth_key: master.authKey } });
	expect(login.status()).toBe(200);
	return ((await login.json()) as { token: string }).token;
}

/** A topic's publish key and id, read off its card on the topics page. */
export async function topicKeys(page: Page, name: string): Promise<{ publishKey: string; topicId: string }> {
	await openTopics(page);
	const publishKey = (await topic(page, name).getByTestId('publish-key').innerText()).trim();
	return { publishKey, topicId: await deriveTopicIdFromPublic(publishKey) };
}

/** Opens the send form on [name]'s card on the topics page, and returns the form. */
export async function openSendForm(page: Page, name: string) {
	await openTopics(page);
	const card = topic(page, name);
	await card.getByRole('tab', { name: 'Test from here' }).click();
	const form = card.getByRole('form', { name: `Send a message to ${name}` });
	await expect(form.getByLabel('Message', { exact: true })).toBeVisible();
	return form;
}

/** The inbox's card for the message titled (or, untitled, starting) [label]. */
export function inboxMessage(page: Page, label: string) {
	return page.getByRole('article', { name: label, exact: true });
}

/** From the lock screen a reload leaves: types the password, waits for the inbox it lands on, then opens [then]. */
export async function unlock(page: Page, then: 'topics' | 'inbox' = 'topics'): Promise<void> {
	await expect(page.getByRole('heading', { level: 1, name: 'Unlock your vault' })).toBeVisible();
	await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: 'Unlock' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Inbox' })).toBeVisible();
	if (then === 'topics') await openTopics(page);
}

/** The page's live socket, routed through Playwright so a test can drop it and keep it from coming back until [restore]. */
export interface LiveSocketControl {
	drop(): Promise<void>;
	restore(): void;
}

export async function controlLiveSocket(page: Page): Promise<LiveSocketControl> {
	let online = true;
	let current: WebSocketRoute | null = null;
	await page.routeWebSocket(/\/v1\/account\/ws$/, async (ws) => {
		if (!online) {
			await ws.close({ code: 1011, reason: 'offline' });
			return;
		}
		current = ws;
		ws.connectToServer();
	});
	return {
		async drop() {
			online = false;
			await current?.close({ code: 1011, reason: 'dropped' });
		},
		restore() {
			online = true;
		}
	};
}
