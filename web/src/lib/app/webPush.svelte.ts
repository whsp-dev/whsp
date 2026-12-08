import { dev } from '$app/environment';
import { resolve } from '$app/paths';
import type { ApiClient } from '$lib/api/client';
import { decodeBase64Url } from '$lib/crypto/base64url';
import { storedTopicKey } from '$lib/crypto';
import { getLocale } from '$lib/paraglide/runtime';
import { browserName } from './browserName';
import { clearKeys, deleteKeys, loadKeys, saveKeys, savePushLocale, type PushTopic } from './pushKeys';
import { closeExpiredNotes } from './pushNotification';
import type { BrowserSubscription, Session } from './session.svelte';

// Notifications in this browser while no tab of the app is open (docs/PROTOCOL.md §4, Devices and Push). Turning them on asks the
// browser's permission, registers the service worker (src/service-worker/), subscribes to web push with the server's key and
// registers the subscription to the account. Off by default; a second setting, also off by default, keeps the unmuted topics' keys
// in IndexedDB so the notifications can say what the messages say (pushKeys.ts; docs/ARCHITECTURE.md, Security model 8).

/** `unsupported`: no web push here (an iPhone's Safari outside the home screen); `blocked`: the person refused it in the browser. */
export type PushStatus = 'unsupported' | 'blocked' | 'off' | 'on';

/** The browser refused to subscribe (no push service reachable, or the permission went). */
export class PushUnavailableError extends Error {}

const DEVICE_KEY = 'whsp.push.device';

/** This browser's device id: random, made once and remembered; it names nothing but this browser in the account. */
function deviceId(): string {
	try {
		const kept = localStorage.getItem(DEVICE_KEY);
		if (kept !== null && /^[A-Za-z0-9_-]{8,64}$/.test(kept)) return kept;
		const made = crypto.randomUUID();
		localStorage.setItem(DEVICE_KEY, made);
		return made;
	} catch {
		// Storage refused (a private window): a new id each time, which only means a new row each time it's turned on.
		return crypto.randomUUID();
	}
}

/** This browser's device id when it has one already, without making one: how the account page tells this browser in the list. */
export function storedDeviceId(): string | null {
	try {
		const kept = localStorage.getItem(DEVICE_KEY);
		return kept !== null && /^[A-Za-z0-9_-]{8,64}$/.test(kept) ? kept : null;
	} catch {
		return null;
	}
}

function supported(): boolean {
	return (
		typeof window !== 'undefined' && 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window
	);
}

function sameKey(current: ArrayBuffer | null, wanted: Uint8Array): boolean {
	if (current === null) return false;
	const bytes = new Uint8Array(current);
	return bytes.length === wanted.length && bytes.every((b, i) => b === wanted[i]);
}

function subscriptionOf(subscription: PushSubscription): BrowserSubscription {
	const keys = subscription.toJSON().keys ?? {};
	const { p256dh, auth } = keys;
	if (p256dh === undefined || auth === undefined) throw new PushUnavailableError('The subscription has no keys');
	return { endpoint: subscription.endpoint, p256dh, auth };
}

export class WebPush {
	status = $state<PushStatus>('off');
	/** Whether this browser keeps the keys its notifications open messages with. */
	content = $state(false);

	readonly #api: ApiClient;
	readonly #session: Session;

	constructor(api: ApiClient, session: Session) {
		this.#api = api;
		this.#session = session;
	}

	/** Reads where things stand in this browser: the permission, the subscription and the kept keys. */
	async refresh(): Promise<void> {
		if (!supported()) {
			this.status = 'unsupported';
			return;
		}
		const subscription = await this.#subscription();
		this.status = Notification.permission === 'denied' ? 'blocked' : subscription === null ? 'off' : 'on';
		this.content = this.status === 'on' && (await loadKeys().catch(() => null)) !== null;
	}

	/** Asks the browser's permission, subscribes and registers this browser to the account. */
	async enable(): Promise<void> {
		if (!supported()) return;
		const permission = await Notification.requestPermission();
		if (permission !== 'granted') {
			this.status = permission === 'denied' ? 'blocked' : 'off';
			return;
		}
		const key = (await this.#api.config()).web_push_key;
		if (key === null) throw new PushUnavailableError('The server has no web push key');
		const registration = await this.#register();
		const wanted = decodeBase64Url(key);
		let subscription = await registration.pushManager.getSubscription();
		if (subscription !== null && !sameKey(subscription.options.applicationServerKey, wanted)) {
			// Subscribed with another server's key (this one's was replaced): the push service would refuse its pushes.
			await subscription.unsubscribe();
			subscription = null;
		}
		try {
			subscription ??= await registration.pushManager.subscribe({
				userVisibleOnly: true,
				applicationServerKey: wanted
			});
		} catch (cause) {
			throw new PushUnavailableError('The browser could not subscribe', { cause });
		}
		try {
			await this.#session.registerBrowser(deviceId(), subscriptionOf(subscription), browserName(navigator.userAgent));
		} catch (error) {
			// Refused (no room on the account, say): a subscription nobody pushes to would read as on after a reload. Subscribing
			// again is quick and asks nothing once the permission is granted, so the retry after making room starts afresh.
			await subscription.unsubscribe().catch(() => undefined);
			throw error;
		}
		await savePushLocale(getLocale()).catch(() => undefined);
		this.status = 'on';
	}

	/** Unsubscribes, removes this browser from the account and deletes the kept keys. */
	async disable(): Promise<void> {
		await this.#forgetHere();
		await this.#session.removeDevice(deviceId()).catch(() => undefined);
		this.status = Notification.permission === 'denied' ? 'blocked' : 'off';
	}

	/** Keeps the unmuted topics' keys here, so notifications say what the messages say; or deletes them. */
	async setContent(on: boolean): Promise<void> {
		if (on) {
			await this.#saveKeys();
			await savePushLocale(getLocale()).catch(() => undefined);
		} else {
			await clearKeys();
		}
		this.content = on;
	}

	/**
	 * After an unlock or a change to the vault: registers this browser again (the newest session, the topics muted now) and rewrites
	 * the kept keys, if those are on. Nothing when notifications are off here.
	 */
	async sync(): Promise<void> {
		await this.refresh();
		if (this.status !== 'on' || this.#session.status !== 'unlocked') return;
		const subscription = await this.#subscription();
		if (subscription === null) return;
		await this.#session.registerBrowser(deviceId(), subscriptionOf(subscription), browserName(navigator.userAgent));
		await savePushLocale(getLocale()).catch(() => undefined);
		if (this.content) await this.#saveKeys();
	}

	/** Signing out: unsubscribe and delete the keys. The server removes the registration with the session. */
	async forget(): Promise<void> {
		if (!supported()) return;
		await this.#forgetHere();
		this.status = Notification.permission === 'denied' ? 'blocked' : 'off';
	}

	/** Closes this browser's notifications whose message expired by [now] (the server's time): the inbox has dropped them. */
	async closeExpired(now: number): Promise<void> {
		if (!supported()) return;
		const registration = await navigator.serviceWorker.getRegistration(resolve('/'));
		if (registration !== undefined) await closeExpiredNotes(registration, now);
	}

	async #forgetHere(): Promise<void> {
		await (await this.#subscription())?.unsubscribe();
		await deleteKeys();
		this.content = false;
	}

	async #saveKeys(): Promise<void> {
		const accountId = this.#session.accountId;
		const vault = this.#session.vault;
		if (accountId === null || vault === null) return;
		const topics: PushTopic[] = await Promise.all(
			vault.topics
				.filter((t) => !t.muted)
				.map(async (t) => ({ name: t.name, key: await storedTopicKey(t.private_key) }))
		);
		await saveKeys({ accountId, topics });
	}

	async #register(): Promise<ServiceWorkerRegistration> {
		await navigator.serviceWorker.register(`${resolve('/')}service-worker.js`, { type: dev ? 'module' : 'classic' });
		return navigator.serviceWorker.ready;
	}

	async #subscription(): Promise<PushSubscription | null> {
		const registration = await navigator.serviceWorker.getRegistration(resolve('/'));
		return (await registration?.pushManager.getSubscription()) ?? null;
	}
}
