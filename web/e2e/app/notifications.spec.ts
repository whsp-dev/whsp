import type { Page, Worker } from '@playwright/test';
import { seal } from '../../src/lib/crypto';
import { encodeBase64Url } from '../../src/lib/crypto/base64url';
import { m } from '../../src/lib/paraglide/messages';
import { APP_URL } from '../ports';
import { addDevices, addTopic, axe, expect, openInbox, settle, signUp, test, topicKeys } from './fixtures';

// Notifications in this browser while the app is closed (docs/PROTOCOL.md §4, Devices and Push), against the real whsp-server. A
// test browser has no push service to subscribe through, so the page's PushManager is a stand-in that hands out a subscription
// whose endpoint and keys the server accepts; the service worker is the real one, and Chromium's DevTools protocol delivers a push
// to it as a push service would, already decrypted. Headless Chromium says notifications are `denied` and won't show them even once
// they are granted, so the page is told they were granted, and the test reads what the service worker asks to show.

/** A subscription a browser could have made: a push service's endpoint, a real P-256 key and a 16-byte secret. */
async function fakeSubscription(): Promise<{ endpoint: string; p256dh: string; auth: string }> {
	const pair = await crypto.subtle.generateKey({ name: 'ECDH', namedCurve: 'P-256' }, true, ['deriveBits']);
	const raw = new Uint8Array(await crypto.subtle.exportKey('raw', pair.publicKey));
	return {
		endpoint: `https://fcm.googleapis.com/fcm/send/e2e-${crypto.randomUUID()}`,
		p256dh: encodeBase64Url(raw),
		auth: encodeBase64Url(crypto.getRandomValues(new Uint8Array(16)))
	};
}

/** Grants notifications and puts the stand-in PushManager in the page before its scripts run. */
async function allowPush(page: Page): Promise<void> {
	await page.context().grantPermissions(['notifications'], { origin: APP_URL });
	await page.addInitScript(
		(subscription) => {
			Object.defineProperty(Notification, 'permission', { get: () => 'granted' });
			Notification.requestPermission = () => Promise.resolve('granted');
			let current: PushSubscription | null = null;
			PushManager.prototype.subscribe = function (options?: PushSubscriptionOptionsInit) {
				const key: unknown = options?.applicationServerKey;
				const fake: unknown = {
					endpoint: subscription.endpoint,
					expirationTime: null,
					options: {
						userVisibleOnly: true,
						applicationServerKey: key instanceof Uint8Array ? new Uint8Array(key).buffer : null
					},
					getKey: () => null,
					toJSON: () => ({
						endpoint: subscription.endpoint,
						keys: { p256dh: subscription.p256dh, auth: subscription.auth }
					}),
					unsubscribe: () => {
						current = null;
						return Promise.resolve(true);
					}
				};
				current = fake as PushSubscription;
				return Promise.resolve(current);
			};
			PushManager.prototype.getSubscription = () => Promise.resolve(current);
		},
		await fakeSubscription()
	);
}

async function openAccount(page: Page): Promise<void> {
	await page
		.getByRole('banner')
		.getByRole('link', { name: /^Account/ })
		.click();
	await expect(page.getByRole('heading', { level: 1, name: 'Account' })).toBeVisible();
}

type Recorded = typeof globalThis & { shown?: string[][] };

/** Has the service worker note each notification it shows, as title and text, rather than show it. */
async function recordNotifications(worker: Worker): Promise<void> {
	await worker.evaluate(() => {
		const shown: string[][] = [];
		(globalThis as Recorded).shown = shown;
		ServiceWorkerRegistration.prototype.showNotification = (title: string, options?: NotificationOptions) => {
			shown.push([title, options?.body ?? '']);
			return Promise.resolve();
		};
	});
}

/** The notifications the service worker has shown, as title and text. */
async function shown(worker: Worker): Promise<string[][]> {
	return worker.evaluate(() => (globalThis as Recorded).shown ?? []);
}

async function storedPush(page: Page): Promise<{ exists: boolean; hasState: boolean; locale: unknown }> {
	return page.evaluate(async () => {
		const exists = (await indexedDB.databases()).some((d) => d.name === 'whsp-push');
		if (!exists) return { exists: false, hasState: false, locale: null };
		const db = await new Promise<IDBDatabase>((resolve, reject) => {
			const request = indexedDB.open('whsp-push');
			request.onsuccess = () => resolve(request.result);
			request.onerror = () => reject(new Error('open failed'));
		});
		const read = (key: string) =>
			new Promise<unknown>((resolve, reject) => {
				const request = db.transaction('keys').objectStore('keys').get(key);
				request.onsuccess = () => resolve(request.result);
				request.onerror = () => reject(new Error('read failed'));
			});
		try {
			return { exists: true, hasState: (await read('state')) !== undefined, locale: (await read('locale')) ?? null };
		} finally {
			db.close();
		}
	});
}

test('notifications turn on and off for this browser', async ({ page, browserName }) => {
	test.skip(browserName !== 'chromium', 'only Chromium lets a test grant notifications');
	await allowPush(page);
	await signUp(page);
	await openAccount(page);
	const panel = page.getByTestId('push-panel');
	expect(await storedPush(page)).toEqual({ exists: false, hasState: false, locale: null });

	await panel.getByRole('button', { name: 'Turn on notifications' }).click();
	await expect(panel.getByTestId('push-status')).toHaveText('Notifications are on for this browser.');
	await expect(panel.getByTestId('push-content-status')).toHaveText(
		'Notifications here only say that a message arrived.'
	);
	expect(await storedPush(page)).toEqual({ exists: true, hasState: false, locale: 'en-GB' });

	await panel.getByRole('button', { name: 'Show what messages say' }).click();
	await expect(panel.getByTestId('push-content-status')).toHaveText('Notifications here show what messages say.');
	expect(await storedPush(page)).toEqual({ exists: true, hasState: true, locale: 'en-GB' });
	await panel.getByRole('button', { name: 'Stop showing what messages say' }).click();
	await expect(panel.getByTestId('push-content-status')).toHaveText(
		'Notifications here only say that a message arrived.'
	);
	expect(await storedPush(page)).toEqual({ exists: true, hasState: false, locale: 'en-GB' });

	await panel.getByRole('button', { name: 'Turn off notifications' }).click();
	await expect(panel.getByRole('button', { name: 'Turn on notifications' })).toBeVisible();
	await expect(panel.getByTestId('push-content')).toBeHidden();
	expect(await storedPush(page)).toEqual({ exists: false, hasState: false, locale: null });
});

test('the inbox offers notifications and turns them on in place', async ({ page, browserName }) => {
	test.skip(browserName !== 'chromium', 'only Chromium lets a test grant notifications');
	await allowPush(page);
	await signUp(page);
	await addTopic(page, 'alerts');
	await openInbox(page);
	const offer = page.getByTestId('push-offer');
	await expect(page.getByTestId('push-link')).toHaveText('notifications off');

	await offer.getByRole('button', { name: 'Turn on notifications' }).click();
	await expect(offer).toBeHidden();
	await expect(page.getByTestId('push-link')).toHaveText('notifications on, text hidden');

	const contentOffer = page.getByTestId('push-content-offer');
	await contentOffer.getByRole('button', { name: 'Show what messages say' }).click();
	await expect(contentOffer).toBeHidden();
	await expect(page.getByTestId('push-link')).toHaveText('notifications on, text shown');

	await page.getByTestId('push-link').click();
	await expect(page.getByRole('heading', { level: 1, name: 'Account' })).toBeVisible();
	await expect(page).toHaveURL(/#notifications$/);
	await expect(page.getByTestId('push-status')).toHaveText('Notifications are on for this browser.');
});

test('keep them private leaves notifications without message text', async ({ page, browserName }) => {
	test.skip(browserName !== 'chromium', 'only Chromium lets a test grant notifications');
	await allowPush(page);
	await signUp(page);
	await addTopic(page, 'alerts');
	await openInbox(page);

	await page.getByTestId('push-offer').getByRole('button', { name: 'Turn on notifications' }).click();
	const contentOffer = page.getByTestId('push-content-offer');
	await contentOffer.getByRole('button', { name: 'Keep them private' }).click();
	await expect(contentOffer).toBeHidden();
	await expect(page.getByTestId('push-link')).toHaveText('notifications on, text hidden');
});

test('not now puts the inbox offer off in this browser', async ({ page, browserName }) => {
	test.skip(browserName !== 'chromium', 'only Chromium lets a test grant notifications');
	await allowPush(page);
	await signUp(page);
	await addTopic(page, 'alerts');
	await openInbox(page);
	const offer = page.getByTestId('push-offer');

	await offer.getByRole('button', { name: 'Not now' }).click();
	await expect(offer).toBeHidden();
	await openAccount(page);
	await openInbox(page);
	await expect(page.getByTestId('push-link')).toHaveText('notifications off');
	await expect(offer).toBeHidden();
});

test('a push shows what the message says only once that is turned on', async ({ page }, testInfo) => {
	test.skip(testInfo.project.name !== 'desktop', 'delivering a push takes Chromium’s DevTools protocol');
	await allowPush(page);
	await signUp(page);
	await addTopic(page, 'alerts');
	const { publishKey, topicId } = await topicKeys(page, 'alerts');
	await openAccount(page);
	const panel = page.getByTestId('push-panel');
	await panel.getByRole('button', { name: 'Turn on notifications' }).click();
	await expect(panel.getByTestId('push-status')).toHaveText('Notifications are on for this browser.');

	const worker = page.context().serviceWorkers()[0] ?? (await page.context().waitForEvent('serviceworker'));
	await recordNotifications(worker);
	const cdp = await page.context().newCDPSession(page);
	const registrations = new Map<string, string>();
	cdp.on('ServiceWorker.workerRegistrationUpdated', ({ registrations: updated }) => {
		for (const r of updated) registrations.set(r.scopeURL, r.registrationId);
	});
	await cdp.send('ServiceWorker.enable');
	await expect.poll(() => registrations.has(`${APP_URL}/`)).toBe(true);
	const push = async (body: string) => {
		const ciphertext = await seal(publishKey, { title: 'nas-01', body });
		const message = { id: 'm1', topic_id: topicId, version: 1, ciphertext, created_at_ms: Date.now(), priority: 3 };
		await cdp.send('ServiceWorker.deliverPushMessage', {
			origin: APP_URL,
			registrationId: registrations.get(`${APP_URL}/`) ?? '',
			data: JSON.stringify({ message_count: 1, topic_id: topicId, message })
		});
	};

	await push('Disk 91% full');
	await expect.poll(() => shown(worker)).toContainEqual(['whsp', 'A new message arrived.']);

	await panel.getByRole('button', { name: 'Show what messages say' }).click();
	await expect(panel.getByTestId('push-content-status')).toHaveText('Notifications here show what messages say.');
	await push('Disk 95% full');
	await expect.poll(() => shown(worker)).toContainEqual(['nas-01', 'Disk 95% full']);

	await page.getByRole('button', { name: 'Sign out' }).click();
	await expect(page.getByRole('heading', { level: 1, name: 'Sign in' })).toBeVisible();
	await expect.poll(() => storedPush(page)).toEqual({ exists: false, hasState: false, locale: null });
});

test('a push in german shows the german notification text from the service worker', async ({ page }, testInfo) => {
	test.skip(testInfo.project.name !== 'desktop', 'delivering a push takes Chromium’s DevTools protocol');
	await allowPush(page);
	await signUp(page);
	await addTopic(page, 'alerts');
	const { publishKey, topicId } = await topicKeys(page, 'alerts');
	await openAccount(page);
	const panel = page.getByTestId('push-panel');
	await panel.getByRole('button', { name: m.account_push_enable({}, { locale: 'en-GB' }) }).click();
	await expect(panel.getByTestId('push-status')).toHaveText(m.account_push_on({}, { locale: 'en-GB' }));

	await Promise.all([
		page.waitForEvent('load'),
		page
			.getByTestId('language-panel')
			.getByLabel(m.app_language_label({}, { locale: 'en-GB' }))
			.selectOption('de')
	]);
	await expect(page.locator('html')).toHaveAttribute('lang', 'de');
	await expect.poll(() => storedPush(page)).toEqual({ exists: true, hasState: false, locale: 'de' });

	const worker = page.context().serviceWorkers()[0] ?? (await page.context().waitForEvent('serviceworker'));
	await recordNotifications(worker);
	const cdp = await page.context().newCDPSession(page);
	const registrations = new Map<string, string>();
	cdp.on('ServiceWorker.workerRegistrationUpdated', ({ registrations: updated }) => {
		for (const r of updated) registrations.set(r.scopeURL, r.registrationId);
	});
	await cdp.send('ServiceWorker.enable');
	await expect.poll(() => registrations.has(`${APP_URL}/`)).toBe(true);

	const push = async (count: number) => {
		const ciphertext = await seal(publishKey, { title: 'nas-01', body: 'Disk 91% full' });
		const message = {
			id: `m${count}`,
			topic_id: topicId,
			version: 1,
			ciphertext,
			created_at_ms: Date.now(),
			priority: 3
		};
		await cdp.send('ServiceWorker.deliverPushMessage', {
			origin: APP_URL,
			registrationId: registrations.get(`${APP_URL}/`) ?? '',
			data: JSON.stringify({ message_count: count, topic_id: topicId, message })
		});
	};

	await push(1);
	await expect
		.poll(() => shown(worker))
		.toContainEqual([m.push_generic_title({}, { locale: 'de' }), m.push_new_messages({ count: 1 }, { locale: 'de' })]);

	await push(2);
	await expect
		.poll(() => shown(worker))
		.toContainEqual([m.push_generic_title({}, { locale: 'de' }), m.push_new_messages({ count: 2 }, { locale: 'de' })]);
});

test('the devices panel lists this browser and removing another signs that one out', async ({
	page,
	request,
	browserName
}) => {
	test.skip(browserName !== 'chromium', 'only Chromium lets a test grant notifications');
	await allowPush(page);
	const { email } = await signUp(page);
	const otherToken = await addDevices(request, email, ['Pixel 8']);
	await openAccount(page);
	const devices = page.getByTestId('devices-panel');
	await expect(devices.getByTestId('device-count')).toHaveText(/1 of 20 devices\s+19 free/);

	await page.getByTestId('push-panel').getByRole('button', { name: 'Turn on notifications' }).click();
	await expect(devices.getByTestId('device-count')).toHaveText(/2 of 20 devices\s+18 free/);
	const rows = devices.getByTestId('device-row');
	// This browser comes first, named by itself, tagged and without Remove.
	await expect(rows.first().getByTestId('device-name')).toHaveText(/^Chrome on /);
	await expect(rows.first()).toContainText('this browser');
	await expect(rows.first()).toContainText(/browser · added/);
	await expect(rows.first().getByRole('button')).toHaveCount(0);
	await expect(rows.nth(1).getByTestId('device-name')).toHaveText('Pixel 8');
	await expect(rows.nth(1).getByTestId('device-active')).toHaveText('active today');

	await devices.getByRole('button', { name: 'Remove Pixel 8' }).click();
	const dialog = page.getByRole('alertdialog', { name: 'Remove “Pixel 8”?' });
	await expect(dialog).toContainText('It’s signed out of whsp');
	await settle(page);
	expect(await axe(page), 'remove dialog').toEqual([]);
	await dialog.getByRole('button', { name: 'Keep it' }).click();
	await expect(rows).toHaveCount(2);

	// A refusal shows in the confirm, which stays for another try.
	let refuse = true;
	await page.route('**/v1/account/devices/*', async (route) => {
		if (!refuse || route.request().method() !== 'DELETE') return route.fallback();
		refuse = false;
		return route.abort('internetdisconnected');
	});
	await devices.getByRole('button', { name: 'Remove Pixel 8' }).click();
	const confirm = dialog.getByRole('button', { name: 'Remove device' });
	await confirm.click();
	await expect(dialog.getByRole('alert')).not.toBeEmpty();
	await expect(rows).toHaveCount(2);
	await confirm.click();
	await expect(dialog).toBeHidden();
	await expect(rows).toHaveCount(1);
	// Focus goes to the row that took its place: this browser's, the one before it.
	await expect(devices.getByRole('listitem').first()).toBeFocused();
	await expect(devices.getByTestId('device-count')).toHaveText(/1 of 20 devices/);
	const signedOut = await request.get('/v1/account/vault', { headers: { authorization: `Bearer ${otherToken}` } });
	expect(signedOut.status()).toBe(401);
});

test('with no room the device inactive the longest is suggested and replacing it turns notifications on', async ({
	page,
	request,
	browserName
}) => {
	test.skip(browserName !== 'chromium', 'only Chromium lets a test grant notifications');
	await allowPush(page);
	const { email } = await signUp(page);
	const oldToken = await addDevices(request, email, ['Galaxy S21']);
	await addDevices(
		request,
		email,
		Array.from({ length: 19 }, (_, i) => `Device ${String(i + 1)}`)
	);
	await openAccount(page);
	const push = page.getByTestId('push-panel');
	await expect(push.getByTestId('push-full')).toHaveText(
		'All 20 places for notifications are taken. Replace one and they turn on here: it’s signed out there.'
	);
	await expect(push.getByRole('button', { name: 'Turn on notifications' })).toHaveCount(0);
	await expect(page.getByTestId('devices-panel').getByTestId('device-count')).toHaveText(/20 of 20 devices\s+full/);
	await settle(page);
	expect(await axe(page), 'no room').toEqual([]);

	await push.getByRole('button', { name: 'Replace Galaxy S21' }).click();
	await expect(push.getByTestId('push-status')).toHaveText('Notifications are on for this browser.');
	const devices = page.getByTestId('devices-panel');
	await expect(devices.getByTestId('device-row').first()).toContainText('this browser');
	await expect(devices.getByText('Galaxy S21')).toHaveCount(0);
	await expect(devices.getByTestId('device-count')).toHaveText(/20 of 20 devices\s+full/);
	const signedOut = await request.get('/v1/account/vault', { headers: { authorization: `Bearer ${oldToken}` } });
	expect(signedOut.status()).toBe(401);
});
