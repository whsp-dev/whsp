import { afterEach, describe, expect, test } from 'vitest';
import { generateTopicKeyPair, openWithStoredKey, seal, storedTopicKey } from '$lib/crypto';
import {
	clearKeys,
	deleteKeys,
	loadKeys,
	loadPushLocale,
	PUSH_DATABASE,
	saveKeys,
	savePushLocale,
	updatePushLocaleIfPresent
} from './pushKeys';

// The kept keys in the real IndexedDB, in Chromium and WebKit: each test leaves no database behind.

describe('kept push keys', () => {
	afterEach(async () => {
		await deleteKeys();
	});

	test('kept keys come back still unexportable and still opening their topic', async () => {
		const pair = await generateTopicKeyPair();
		await saveKeys({ accountId: 'a1', topics: [{ name: 'alerts', key: await storedTopicKey(pair.privateKey) }] });

		const kept = await loadKeys();
		expect(kept?.accountId).toBe('a1');
		const topic = kept?.topics[0];
		expect(topic?.name).toBe('alerts');
		if (topic === undefined) throw new Error('no topic kept');
		expect(topic.key.privateKey.extractable).toBe(false);
		await expect(crypto.subtle.exportKey('jwk', topic.key.privateKey)).rejects.toThrow();
		const sealed = await seal(pair.publicKey, { body: 'hi' });
		expect((await openWithStoredKey(topic.key, pair.topicId, sealed)).body).toBe('hi');
	});

	test('nothing kept reads as null and deleting removes the database', async () => {
		expect(await loadKeys()).toBeNull();
		const pair = await generateTopicKeyPair();
		await saveKeys({ accountId: 'a1', topics: [{ name: 'alerts', key: await storedTopicKey(pair.privateKey) }] });
		await deleteKeys();
		expect(await loadKeys()).toBeNull();
		expect(await loadPushLocale()).toBeNull();
		expect((await indexedDB.databases()).map((d) => d.name)).not.toContain(PUSH_DATABASE);
	});

	test('push locale is kept separately from topic keys and survives clearKeys', async () => {
		expect(await loadPushLocale()).toBeNull();
		await updatePushLocaleIfPresent('en-GB');
		expect((await indexedDB.databases()).map((d) => d.name)).not.toContain(PUSH_DATABASE);

		await savePushLocale('en-GB');
		expect(await loadPushLocale()).toBe('en-GB');
		expect(await loadKeys()).toBeNull();

		const pair = await generateTopicKeyPair();
		await saveKeys({ accountId: 'a1', topics: [{ name: 'alerts', key: await storedTopicKey(pair.privateKey) }] });
		expect(await loadPushLocale()).toBe('en-GB');
		expect((await loadKeys())?.accountId).toBe('a1');

		await clearKeys();
		expect(await loadKeys()).toBeNull();
		expect(await loadPushLocale()).toBe('en-GB');
	});
});
