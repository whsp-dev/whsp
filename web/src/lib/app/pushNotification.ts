import { obj, relayMessage, str } from '$lib/api/client';
import { openWithStoredKey } from '$lib/crypto';
import { m } from '$lib/paraglide/messages';
import type { Locale } from '$lib/paraglide/runtime';
import type { PushKeys } from './pushKeys';

// The notification a web push becomes in the service worker (docs/PROTOCOL.md §4, Push). The push says how many messages came, the
// newest one's topic, and that message still sealed to its topic when it fit. With this browser's kept keys (pushKeys.ts) it shows
// the message's own title and text; without them, only that something came. A push it can't read at all still shows: a browser
// requires every push to show a notification. A notification showing a message is withdrawn once that message has expired
// (docs/PROTOCOL.md §3, Sync, Expiry on the client): a service worker keeps no timers, so the next push and the open app close it.

/** What `showNotification` is called with. */
export interface PushNote {
	title: string;
	options: Omit<NotificationOptions, 'data'> & { data: NoteData };
}

/** What a notification carries: the page a click opens, and when the message it shows expires, if it shows one. */
export interface NoteData {
	url: string;
	expiresAtMs?: number;
}

/** The app's inbox, which a click on a notification opens. */
export const INBOX_PATH = '/app';
const ICON = '/apple-touch-icon.png';
const TAG = 'whsp';
/** Messages of this priority and above stay on screen until dismissed (`requireInteraction`). */
const URGENT_PRIORITY = 4;

interface Payload {
	count: number;
	topicId: string | null;
	message: ReturnType<typeof relayMessage> | null;
}

function readPayload(data: unknown): Payload {
	try {
		const o = obj(data);
		const count = typeof o.message_count === 'number' && o.message_count >= 1 ? Math.floor(o.message_count) : 1;
		const topicId = str(o, 'topic_id');
		let message = null;
		try {
			message = o.message === undefined ? null : relayMessage(obj(o.message));
		} catch {
			// A message this version can't read: show the push as if it had none.
		}
		return { count, topicId, message: message?.topic_id === topicId ? message : null };
	} catch {
		return { count: 1, topicId: null, message: null };
	}
}

function note(title: string, body: string, tag: string, requireInteraction = false, expiresAtMs?: number): PushNote {
	const data: NoteData = { url: INBOX_PATH };
	if (expiresAtMs !== undefined) data.expiresAtMs = expiresAtMs;
	return { title, options: { body, tag, icon: ICON, requireInteraction, data } };
}

/** Whether a shown notification's message has expired by [now]: it's closed. One that shows no message stays. */
export function noteExpired(data: unknown, now: number): boolean {
	if (typeof data !== 'object' || data === null) return false;
	const expires = (data as Record<string, unknown>).expiresAtMs;
	return typeof expires === 'number' && expires <= now;
}

/** Closes [registration]'s notifications whose message expired by [now]. */
export async function closeExpiredNotes(registration: ServiceWorkerRegistration, now: number): Promise<void> {
	for (const shown of await registration.getNotifications()) if (noteExpired(shown.data, now)) shown.close();
}

/** The notification for a push's JSON [data], opened with [keys] when this browser keeps them. */
export async function notificationFor(data: unknown, keys: PushKeys | null, locale?: Locale): Promise<PushNote> {
	const options = locale === undefined ? undefined : { locale };
	const { count, topicId, message } = readPayload(data);
	const topic = topicId === null ? undefined : keys?.topics.find((t) => t.key.topicId === topicId);
	if (topic === undefined || topicId === null) {
		return note(m.push_generic_title({}, options), m.push_new_messages({ count }, options), TAG);
	}
	if (message !== null) {
		try {
			const payload = await openWithStoredKey(topic.key, topicId, message.ciphertext);
			const urgent = message.priority >= URGENT_PRIORITY;
			return note(payload.title ?? topic.name, payload.body, topicId, urgent, message.expires_at_ms);
		} catch {
			// A message that doesn't open with the kept key (the topic's key changed): say it came, in its topic.
		}
	}
	return note(topic.name, m.push_new_messages({ count }, options), topicId, false, message?.expires_at_ms);
}
