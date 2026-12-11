import { ApiClient } from '$lib/api/client';
import { ServerClock } from '$lib/api/serverClock';
import { browserCache } from './idbCache';
import { Inbox } from './inbox.svelte';
import { Limits } from './limits.svelte';
import { browserConnect, liveUrl } from './live';
import { localEmailMemory, Session } from './session.svelte';
import { reloadForUpdate } from './update';
import { WebPush } from './webPush.svelte';

/** The server's time as its answers tell it, which a message's expiry is judged by (docs/PROTOCOL.md §3, Sync). */
export const serverClock = new ServerClock();

/** The client for the origin the app was served from. */
export const api = new ApiClient(undefined, '', serverClock);
// A server that wants a newer page than this one (design/force-update.md): the server serves the current web, so reload for it.
api.onUpdateRequired = () => void reloadForUpdate();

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
	},
	reloadForUpdate: () => reloadForUpdate(),
	planChanged: (token) => void limits.refresh(token)
});

/**
 * The account's caps and plan: asked for once the session unlocks (the app's layout), after a topic is added or deleted and when a
 * send is refused for the plan (the session's `planChanged`), and after paying (the account page).
 */
export const limits = new Limits({
	config: () => api.config(),
	account: (token) => api.account(token),
	topics: (token) => api.topics(token)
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
	clock: serverClock,
	onSessionEnded: () => session.sessionEnded(),
	onUpdateRequired: () => void reloadForUpdate(),
	// A message of a topic made on another device: the vault changed, so it's fetched again and the topic's messages open.
	onUnknownTopics: () => void session.refreshVault(),
	// A topic that left the account: gone only if a fresh vault still holds it (deleted elsewhere, it's out of the vault first).
	onTopicsSuspected: (topicIds) => session.topicsSuspected(topicIds),
	// The cache started over, so a `topic_removed` may have been missed: the account's topics are checked again.
	onStartedOver: () => void session.checkTopics()
});

// When the inbox drops messages (expired, or removed by the relay), a notification still showing an expired one comes down too.
inbox.listen((event) => {
	if (event.type === 'removed') void webPush.closeExpired(serverClock.now()).catch(() => undefined);
});
