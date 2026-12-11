import AxeBuilder from '@axe-core/playwright';
import {
	test as base,
	expect,
	type APIRequestContext,
	type Browser,
	type Page,
	type WebSocketRoute
} from '@playwright/test';
import {
	decryptVaultJson,
	deriveMasterKeys,
	deriveTopicIdFromPublic,
	generatePairingKeyPair,
	openDeviceBundle,
	seal,
	sealDeviceName,
	unwrapVaultDataKey,
	WhspProtocol,
	type DeviceBundlePayload,
	type NotificationInput,
	type PairingKeyPair
} from '../../src/lib/crypto';
import { encodeBase64Url } from '../../src/lib/crypto/base64url';
import { utf8 } from '../../src/lib/crypto/bytes';
import { gcmSeal } from '../../src/lib/crypto/primitives';
import { m } from '../../src/lib/paraglide/messages';
import { type Locale } from '../../src/lib/paraglide/runtime';
import { ADMIN_EMAIL, APP_URL } from '../ports';

// What the app's tests share: the real whsp-server as the base URL, a made-up client address per test, and a few steps.

export const PASSWORD = 'correct horse battery staple';

export const test = base.extend({
	baseURL: async ({}, use) => {
		await use(APP_URL);
	},
	// The server limits sign-ins and recoveries per client address, and trusts 127.0.0.1 to name the client (e2e/whsp-server.ts):
	// a made-up address for each test gives each its own budget, however many run in parallel.
	extraHTTPHeaders: async ({}, use) => {
		await use({ 'x-forwarded-for': madeUpAddress() });
	}
});

const octet = () => Math.floor(Math.random() * 254) + 1;

/** A client address of its own, for the server's limits per address. */
export function madeUpAddress(): string {
	return `10.${octet()}.${octet()}.${octet()}`;
}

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

/** Stops transitions and waits for running animations, so axe reads colours as they end up (a dialog fades in). */
export async function settle(page: Page): Promise<void> {
	await page.addStyleTag({
		content: '*, *::before, *::after { transition: none !important; animation: none !important; }'
	});
	await page.evaluate(() => Promise.allSettled(document.getAnimations().map((a) => a.finished)));
}

/**
 * Turns transitions and animations off (the heading's cursor blinks forever), so axe measures the colours a theme switch or a
 * dialog ends on, not a frame on the way: WebKit under load can still be fading a control's colour well after the switch.
 */
export async function checkA11y(page: Page, what: string, locale: Locale = 'en-GB') {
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

/** The app's navigation, there once the vault is open on any of its pages. */
function appNav(page: Page, locale: Locale) {
	return page.getByRole('navigation', { name: m.app_nav_label({}, { locale }) });
}

/**
 * Reads the recovery key off the page and types its end back, as a person who saved it does. The app then opens on the page
 * that sent the person to sign in, or the inbox.
 */
export async function confirmRecoveryKey(page: Page, locale: Locale = 'en-GB'): Promise<string> {
	const key = (await page.getByTestId('recovery-key').innerText()).trim();
	expect(key).toMatch(/^whsp_rec_[A-Za-z0-9_-]{43}$/);
	await page.getByLabel(m.app_recovery_key_confirm_label({ count: 6 }, { locale })).fill(key.slice(-6));
	await page.getByRole('button', { name: m.app_recovery_key_confirm_submit({}, { locale }), exact: true }).click();
	await expect(appNav(page, locale)).toBeVisible();
	return key;
}

/** A new account, signed in and on its inbox, and its recovery key. */
export async function signUp(
	page: Page,
	email = uniqueEmail(),
	locale: Locale = 'en-GB'
): Promise<{ email: string; recoveryKey: string }> {
	await page.goto('/app/sign-up');
	await page.getByLabel(m.signup_email_label({}, { locale })).fill(email);
	await page.getByLabel(m.signup_password_label({}, { locale }), { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: m.signup_submit({}, { locale }) }).click();
	await expect(page.getByRole('heading', { level: 1, name: m.signup_heading_saved({}, { locale }) })).toBeVisible();
	const recoveryKey = await confirmRecoveryKey(page, locale);
	await expect(page.getByRole('heading', { level: 1, name: m.inbox_title({}, { locale }) })).toBeVisible();
	return { email, recoveryKey };
}

/**
 * Signs in as the server's admin: signs the account up the first time, and signs in when another test or project already did
 * (the server has one admin address, and every project shares the server).
 */
export async function signInAsAdmin(page: Page): Promise<void> {
	await page.goto('/app/sign-up');
	await page.getByLabel(m.signup_email_label()).fill(ADMIN_EMAIL);
	await page.getByLabel(m.signup_password_label(), { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: m.signup_submit() }).click();
	const saved = page.getByRole('heading', { level: 1, name: m.signup_heading_saved() });
	const taken = page.getByText(m.error_email_taken());
	await expect(saved.or(taken)).toBeVisible();
	if (await saved.isVisible()) {
		await confirmRecoveryKey(page);
	} else {
		await page.goto('/app/sign-in');
		await signIn(page, ADMIN_EMAIL, PASSWORD);
	}
	await expect(page.getByRole('heading', { level: 1, name: m.inbox_title() })).toBeVisible();
}

export async function signIn(page: Page, email: string, password: string, locale: Locale = 'en-GB'): Promise<void> {
	await page.getByLabel(m.signin_email_label({}, { locale })).fill(email);
	await page.getByLabel(m.signin_password_label({}, { locale }), { exact: true }).fill(password);
	await page.getByRole('button', { name: m.signin_submit({}, { locale }) }).click();
}

/** Goes to the topics page through the app's own navigation: a page load would lock the vault. */
export async function openTopics(page: Page, locale: Locale = 'en-GB'): Promise<void> {
	const heading = page.getByRole('heading', { level: 1, name: m.topics_title({}, { locale }) });
	if (await heading.isVisible()) return;
	await page
		.getByRole('navigation', { name: m.app_nav_label({}, { locale }) })
		.getByRole('link', { name: m.app_nav_topics({}, { locale }) })
		.click();
	await expect(heading).toBeVisible();
}

/** Goes to the inbox the same way. */
export async function openInbox(page: Page, locale: Locale = 'en-GB'): Promise<void> {
	const heading = page.getByRole('heading', { level: 1, name: m.inbox_title({}, { locale }) });
	if (await heading.isVisible()) return;
	await page
		.getByRole('navigation', { name: m.app_nav_label({}, { locale }) })
		.getByRole('link', { name: m.app_nav_inbox({}, { locale }) })
		.click();
	await expect(heading).toBeVisible();
}

export async function addTopic(page: Page, name: string, locale: Locale = 'en-GB'): Promise<void> {
	await openTopics(page, locale);
	await page.getByLabel(m.topics_new_label({}, { locale })).fill(name);
	await page.getByRole('button', { name: m.topics_add({}, { locale }) }).click();
	await expect(topic(page, name)).toBeVisible();
}

export function topic(page: Page, name: string) {
	return page.getByRole('article', { name });
}

export async function signOut(page: Page, locale: Locale = 'en-GB'): Promise<void> {
	await page.getByRole('button', { name: m.app_sign_out({}, { locale }) }).click();
	await expect(page.getByRole('heading', { level: 1, name: m.signin_heading({}, { locale }) })).toBeVisible();
}

/** A `whsp login` in progress: the CLI's own key pair, the pairing the server made for it, and the link it prints. */
export interface CliLogin {
	cli: PairingKeyPair;
	pairingId: string;
	code: string;
	/** What follows `#` in the link: the CLI's key and its name, which only the browser ever sees. */
	fragment: string;
	link: string;
}

/** What `whsp login` does before it prints the link, against the real server: a key pair of its own and a pairing for it. */
export async function startCliLogin(request: APIRequestContext, deviceName = 'build-box'): Promise<CliLogin> {
	const cli = await generatePairingKeyPair();
	const response = await request.post('/v1/auth/device/start', {
		data: { cli_public_key: cli.publicKey }
	});
	expect(response.status()).toBe(201);
	const started = (await response.json()) as { pairing_id: string; user_code: string };
	const fragment = `pub=${cli.publicKey}&name=${encodeURIComponent(deviceName)}`;
	return {
		cli,
		pairingId: started.pairing_id,
		code: started.user_code,
		fragment,
		link: `/app/pair?code=${started.user_code}#${fragment}`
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
 * server.
 */
export async function upgradeVault(request: APIRequestContext, email: string): Promise<void> {
	await changeVault(request, email, (vault) => ({ ...vault, version: WhspProtocol.VAULT_VERSION + 1 }));
}

/** What another client might leave in [email]'s vault: its webhook topics with no token, so no URL to post to. */
export async function dropWebhookTokens(request: APIRequestContext, email: string): Promise<void> {
	await changeVault(request, email, (vault) => ({
		...vault,
		topics: (vault.topics as Record<string, unknown>[]).map((topic) => {
			const rest = { ...topic };
			delete rest.webhook_token;
			return rest;
		})
	}));
}

/**
 * Writes [email]'s vault back through the real server as [change] makes it, as another device would. This app's crypto refuses to
 * encrypt a vault it wouldn't write, so the stand-in seals it with the AES-GCM step underneath.
 */
async function changeVault(
	request: APIRequestContext,
	email: string,
	change: (vault: Record<string, unknown>) => Record<string, unknown>
): Promise<void> {
	const master = await deriveMasterKeys(email, PASSWORD);
	const login = await request.post('/v1/auth/login', { data: { email, auth_key: master.authKey } });
	expect(login.status()).toBe(200);
	const session = (await login.json()) as {
		token: string;
		vault: { revision: number; encrypted_vault: string; password_wrapped_key: string };
	};
	const key = await unwrapVaultDataKey(master.passwordUnlockKey, session.vault.password_wrapped_key, 'password');
	const vault = change(await decryptVaultJson(key, session.vault.encrypted_vault));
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

/**
 * Signs [email]'s account in once more, as another device of its own, and registers [names] to it as Android devices, in that order
 * (the first is the one active longest ago), each name sealed with the vault key as the app seals it. The token they're tied to:
 * removing one of them from the web signs that session out.
 */
export async function addDevices(request: APIRequestContext, email: string, names: string[]): Promise<string> {
	const master = await deriveMasterKeys(email, PASSWORD);
	const login = await request.post('/v1/auth/login', { data: { email, auth_key: master.authKey } });
	expect(login.status()).toBe(200);
	const session = (await login.json()) as { token: string; vault: { password_wrapped_key: string } };
	const key = await unwrapVaultDataKey(master.passwordUnlockKey, session.vault.password_wrapped_key, 'password');
	for (const name of names) {
		const id = `e2e-${crypto.randomUUID()}`;
		const put = await request.put(`/v1/account/devices/${id}`, {
			headers: { authorization: `Bearer ${session.token}` },
			data: { platform: 'android', push_token: `fid-${id}`, sealed_name: await sealDeviceName(key, id, name) }
		});
		expect(put.status()).toBe(201);
	}
	return session.token;
}

/** A topic's publish key and id, read off its card on the topics page. */
export async function topicKeys(
	page: Page,
	name: string,
	locale: Locale = 'en-GB'
): Promise<{ publishKey: string; topicId: string }> {
	await openTopics(page, locale);
	const publishKey = (await topic(page, name).getByTestId('publish-key').innerText()).trim();
	return { publishKey, topicId: await deriveTopicIdFromPublic(publishKey) };
}

/** Opens the send form on [name]'s card on the topics page, and returns the form. */
export async function openSendForm(page: Page, name: string, locale: Locale = 'en-GB') {
	await openTopics(page, locale);
	const card = topic(page, name);
	await card.getByRole('tab', { name: m.topic_send_browser({}, { locale }) }).click();
	const form = card.getByRole('form', { name: m.send_form_label({ name }, { locale }) });
	await expect(form.getByLabel(m.send_body_label({}, { locale }), { exact: true })).toBeVisible();
	return form;
}

/** The inbox's card for the message titled (or, untitled, starting) [label]. */
export function inboxMessage(page: Page, label: string) {
	return page.getByRole('article', { name: label, exact: true });
}

/** From the lock screen a reload leaves: types the password, waits for the inbox it lands on, then opens [then]. */
/** Types the password on the lock screen and unlocks, without waiting for where that leads. */
export async function submitUnlock(page: Page): Promise<void> {
	await expect(page.getByRole('heading', { level: 1, name: m.signin_heading_unlock() })).toBeVisible();
	await page.getByLabel(m.signin_password_label(), { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: m.signin_submit_unlock() }).click();
}

export async function unlock(page: Page, then: 'topics' | 'inbox' = 'topics', locale: Locale = 'en-GB'): Promise<void> {
	await expect(page.getByRole('heading', { level: 1, name: m.signin_heading_unlock({}, { locale }) })).toBeVisible();
	await page.getByLabel(m.signin_password_label({}, { locale }), { exact: true }).fill(PASSWORD);
	await page.getByRole('button', { name: m.signin_submit_unlock({}, { locale }) }).click();
	// Unlocking returns to the page that was open, so go on from wherever that is.
	await expect(appNav(page, locale)).toBeVisible();
	if (then === 'topics') await openTopics(page, locale);
	else await openInbox(page, locale);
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

/** A topic's keys as a script holding only the publish key has them. */
export interface PublishKeys {
	publishKey: string;
	topicId: string;
}

/** What a script holding only the publish key does: seal here, post to the relay. [from] is the client address it posts as. */
export async function publish(
	request: APIRequestContext,
	keys: PublishKeys,
	payload: NotificationInput,
	from?: string
): Promise<{ id: string }> {
	const response = await request.post(`/v1/topics/${keys.topicId}`, {
		data: {
			version: 1,
			ciphertext: await seal(keys.publishKey, payload),
			ttl_seconds: 3_600,
			priority: payload.priority ?? 3
		},
		headers: from === undefined ? undefined : { 'x-forwarded-for': from }
	});
	expect(response.status()).toBe(202);
	return (await response.json()) as { id: string };
}

/**
 * Publishes [count] messages, oldest first, to [topics] in turn, each from its own address (publishing is limited per address).
 * [payload] gives message [i]'s.
 */
export async function publishMany(
	request: APIRequestContext,
	topics: readonly PublishKeys[],
	count: number,
	payload: (i: number) => NotificationInput
): Promise<void> {
	const [a, b] = [octet(), octet()];
	for (let i = 0; i < count; i++) {
		const keys = topics[i % topics.length];
		if (keys === undefined) throw new Error('no topic to publish to');
		await publish(request, keys, payload(i), `10.${a}.${(b + Math.floor(i / 250)) % 255}.${(i % 250) + 1}`);
	}
}

/** The same account signed in on a new device: another browser, with an empty cache. Close it when done. */
export async function newDevice(
	browser: Browser,
	email: string,
	locale: Locale = 'en-GB'
): Promise<{ page: Page; close: () => Promise<void> }> {
	const { viewport, userAgent, deviceScaleFactor, isMobile, hasTouch } = test.info().project.use;
	const context = await browser.newContext({
		viewport,
		userAgent,
		deviceScaleFactor,
		isMobile,
		hasTouch,
		locale: locale === 'en-GB' ? undefined : locale,
		baseURL: APP_URL,
		extraHTTPHeaders: { 'x-forwarded-for': madeUpAddress() }
	});
	const page = await context.newPage();
	await page.goto('/app/sign-in');
	await signIn(page, email, PASSWORD, locale);
	await expect(page.getByRole('heading', { level: 1, name: m.inbox_title({}, { locale }) })).toBeVisible();
	return { page, close: () => context.close() };
}

/** Scrolls the page to its end. */
export async function scrollToEnd(page: Page): Promise<void> {
	await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
}

/** What the browser keeps in IndexedDB: the databases by name, and the inbox cache's records. */
export async function storedCache(
	page: Page
): Promise<{ databases: string[]; messages: Record<string, unknown>[]; meta: unknown[] }> {
	return page.evaluate(async () => {
		const databases = (await indexedDB.databases()).flatMap((d) => (d.name === undefined ? [] : [d.name]));
		if (!databases.includes('whsp-cache')) return { databases, messages: [], meta: [] };
		const db = await new Promise<IDBDatabase>((resolve, reject) => {
			const request = indexedDB.open('whsp-cache');
			request.onsuccess = () => resolve(request.result);
			request.onerror = () => reject(new Error('open failed'));
		});
		const all = (store: string) =>
			new Promise<unknown[]>((resolve, reject) => {
				const request = db.transaction(store).objectStore(store).getAll();
				request.onsuccess = () => resolve(request.result as unknown[]);
				request.onerror = () => reject(new Error('read failed'));
			});
		try {
			return { databases, messages: (await all('messages')) as Record<string, unknown>[], meta: await all('meta') };
		} finally {
			db.close();
		}
	});
}
