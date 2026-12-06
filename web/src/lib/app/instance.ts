import { ApiClient } from '$lib/api/client';
import { browserCache } from './idbCache';
import { Inbox } from './inbox.svelte';
import { browserConnect, liveUrl } from './live';
import { localEmailMemory, Session } from './session.svelte';
import { WebPush } from './webPush.svelte';

/** The client for the origin the app was served from. */
export const api = new ApiClient();

/**
 * The page's one session, made when /app first loads; a reload makes a new one, locked if an email is remembered. Signing out, or
 * leaving the account from the lock screen, deletes the inbox's cache too, and this browser's push subscription and kept keys.
 */
export const session = new Session({
	api,
	remembered: localEmailMemory(),
	forget: async () => {
		await inbox.forget();
		await webPush.forget();
	}
});

/** Notifications in this browser while the app is closed: off until the person turns them on on the account page. */
export const webPush = new WebPush(api, session);

/**
 * The page's live inbox, on the origin the app was served from, with its ciphertext cache in IndexedDB. The app's layout starts it
 * when the session unlocks and stops it when it locks, so moving between pages keeps one connection.
 */
export const inbox = new Inbox({
	connect: (handlers) => browserConnect(liveUrl(new URL(location.href)))(handlers),
	history: (token, query) => api.history(token, query),
	cache: browserCache(),
	onSessionEnded: () => session.sessionEnded()
});
