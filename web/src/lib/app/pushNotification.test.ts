import { describe, expect, test } from 'vitest';
import { generateTopicKeyPair, seal, storedTopicKey, type TopicKeyPair } from '$lib/crypto';
import { noteExpired, notificationFor } from './pushNotification';
import type { PushKeys } from './pushKeys';

// What a web push shows (docs/PROTOCOL.md §4, Push), with the real WebCrypto: the message itself with this browser's kept keys,
// only that something came without them.

async function keep(accountId: string, ...topics: [string, TopicKeyPair][]): Promise<PushKeys> {
	return {
		accountId,
		topics: await Promise.all(
			topics.map(async ([name, pair]) => ({ name, key: await storedTopicKey(pair.privateKey) }))
		)
	};
}

async function push(
	pair: TopicKeyPair,
	count: number,
	priority = 3,
	body = 'Disk 91% full',
	title?: string
): Promise<unknown> {
	const ciphertext = await seal(pair.publicKey, { title, body });
	return {
		message_count: count,
		topic_id: pair.topicId,
		message: { id: 'm1', topic_id: pair.topicId, version: 1, ciphertext, created_at_ms: 5, priority }
	};
}

describe('push notifications', () => {
	test('with the topic’s key a push shows the message’s own title and text', async () => {
		const alerts = await generateTopicKeyPair();
		const note = await notificationFor(
			await push(alerts, 1, 3, 'Disk 91% full', 'nas-01'),
			await keep('a1', ['alerts', alerts])
		);
		expect(note.title).toBe('nas-01');
		expect(note.options).toMatchObject({ body: 'Disk 91% full', tag: alerts.topicId, requireInteraction: false });
		expect(note.options.data.url).toBe('/app');
	});

	test('a message without a title is named by its topic and an urgent one stays', async () => {
		const alerts = await generateTopicKeyPair();
		const note = await notificationFor(await push(alerts, 1, 5), await keep('a1', ['alerts', alerts]));
		expect(note.title).toBe('alerts');
		expect(note.options.requireInteraction).toBe(true);
	});

	test('without kept keys a push only says how many came', async () => {
		const alerts = await generateTopicKeyPair();
		const one = await notificationFor(await push(alerts, 1), null);
		expect(one.title).toBe('whsp');
		expect(one.options.body).toBe('A new message arrived.');
		expect(one.options.body).not.toContain('Disk');
		expect((await notificationFor(await push(alerts, 4), null)).options.body).toBe('4 new messages arrived.');
	});

	test('a topic whose key isn’t kept shows nothing of it', async () => {
		const [kept, muted] = [await generateTopicKeyPair(), await generateTopicKeyPair()];
		const note = await notificationFor(await push(muted, 2), await keep('a1', ['alerts', kept]));
		expect(note.title).toBe('whsp');
		expect(note.options.body).toBe('2 new messages arrived.');
		expect(note.options.tag).toBe('whsp');
	});

	test('a push without its message names the topic and the count', async () => {
		const alerts = await generateTopicKeyPair();
		const note = await notificationFor(
			{ message_count: 3, topic_id: alerts.topicId },
			await keep('a1', ['alerts', alerts])
		);
		expect([note.title, note.options.body]).toEqual(['alerts', '3 new messages arrived.']);
	});

	test('a message that won’t open or a push that isn’t one still shows a notification', async () => {
		const [alerts, other] = [await generateTopicKeyPair(), await generateTopicKeyPair()];
		const keys = await keep('a1', ['alerts', alerts]);
		// Sealed to another topic's key, but claiming to be this topic's: the kept key won't open it.
		const ciphertext = await seal(other.publicKey, { body: 'forged' });
		const message = { id: 'm1', topic_id: alerts.topicId, version: 1, ciphertext, created_at_ms: 5, priority: 3 };
		const wrongKey = await notificationFor({ message_count: 1, topic_id: alerts.topicId, message }, keys);
		expect([wrongKey.title, wrongKey.options.body]).toEqual(['alerts', 'A new message arrived.']);
		for (const junk of [null, 'text', { topic_id: 7 }, []]) {
			expect((await notificationFor(junk, keys)).title).toBe('whsp');
		}
	});

	test('a notification showing a message carries its expiry and comes down once it has passed', async () => {
		const alerts = await generateTopicKeyPair();
		const data = (await push(alerts, 1)) as { message: Record<string, unknown> };
		data.message.expires_at_ms = 9_000;
		const shown = await notificationFor(data, await keep('a1', ['alerts', alerts]));
		expect(shown.options.data).toEqual({ url: '/app', expiresAtMs: 9_000 });
		expect(noteExpired(shown.options.data, 8_999)).toBe(false);
		expect(noteExpired(shown.options.data, 9_000)).toBe(true);
		// One that shows no message, or from before the field, stays until dismissed.
		const generic = await notificationFor(data, null);
		expect(generic.options.data).toEqual({ url: '/app' });
		expect(noteExpired(generic.options.data, Number.MAX_SAFE_INTEGER)).toBe(false);
		expect(noteExpired(null, 1)).toBe(false);
	});

	test('accepts an explicit locale for generic notifications', async () => {
		const alerts = await generateTopicKeyPair();
		const english = await notificationFor(await push(alerts, 2), null, 'en-GB');
		expect(english.title).toBe('whsp');
		expect(english.options.body).toBe('2 new messages arrived.');

		const german = await notificationFor(await push(alerts, 2), null, 'de');
		expect(german.title).toBe('whsp');
		expect(german.options.body).toBe('2 neue Nachrichten sind eingetroffen.');
	});
});
