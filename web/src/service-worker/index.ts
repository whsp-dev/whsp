/// <reference types="@sveltejs/kit" />
/// <reference no-default-lib="true"/>
/// <reference lib="esnext" />
/// <reference lib="webworker" />

import { loadKeys, loadPushLocale } from '$lib/app/pushKeys';
import { closeExpiredNotes, INBOX_PATH, notificationFor } from '$lib/app/pushNotification';
import { negotiateLocale } from '$lib/locale';

// The service worker, registered only when the person turns notifications on (webPush.svelte.ts): it caches nothing and serves
// nothing, it only turns web pushes into notifications (docs/PROTOCOL.md §4, Push) and opens the app when one is clicked.

const worker = self as unknown as ServiceWorkerGlobalScope;

worker.addEventListener('install', () => void worker.skipWaiting());
worker.addEventListener('activate', (event) => event.waitUntil(worker.clients.claim()));

worker.addEventListener('push', (event) => {
	event.waitUntil(
		(async () => {
			let data: unknown = null;
			try {
				data = event.data?.json() ?? null;
			} catch {
				// Not JSON: still a push, which must show a notification.
			}
			// A worker keeps no timers: each push is when what expired since the last one comes down (by this device's clock;
			// closing one early deletes nothing).
			await closeExpiredNotes(worker.registration, Date.now()).catch(() => undefined);
			const [keys, storedLocale] = await Promise.all([
				loadKeys().catch(() => null),
				loadPushLocale().catch(() => null)
			]);
			const locale = storedLocale ?? negotiateLocale(worker.navigator.languages);
			const { title, options } = await notificationFor(data, keys, locale);
			await worker.registration.showNotification(title, options);
		})()
	);
});

worker.addEventListener('notificationclick', (event) => {
	event.notification.close();
	event.waitUntil(
		(async () => {
			const inbox = new URL(INBOX_PATH, worker.location.origin);
			const windows = await worker.clients.matchAll({ type: 'window', includeUncontrolled: true });
			const open = windows.find((client) => new URL(client.url).pathname.startsWith(inbox.pathname));
			if (open !== undefined) await open.focus();
			else await worker.clients.openWindow(inbox.href);
		})()
	);
});
