/// <reference types="@sveltejs/kit" />
/// <reference no-default-lib="true"/>
/// <reference lib="esnext" />
/// <reference lib="webworker" />

import { loadKeys } from '$lib/app/pushKeys';
import { INBOX_PATH, notificationFor } from '$lib/app/pushNotification';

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
			const keys = await loadKeys().catch(() => null);
			const { title, options } = await notificationFor(data, keys);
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
