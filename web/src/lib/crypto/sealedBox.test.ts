import { describe, expect, test } from 'vitest';
import { decodeBase64Url, encodeBase64Url } from './base64url';
import {
	derivePublicKeyFromSecret,
	deriveTopicIdFromPublic,
	generateTopicKeyPair,
	isValidTopicId,
	open,
	openWithStoredKey,
	seal,
	storedTopicKey,
	WhspCryptoError
} from './index';
import { decodeSecretKey } from './keys';

describe('topic keys', () => {
	test('a new key pair has the documented sizes and a matching topic id', async () => {
		const pair = await generateTopicKeyPair();
		expect(pair.publicKey).toMatch(/^whsp_pub_[A-Za-z0-9_-]+$/);
		expect(pair.privateKey).toMatch(/^whsp_sec_[A-Za-z0-9_-]+$/);
		expect(decodeBase64Url(pair.publicKey.slice('whsp_pub_'.length))).toHaveLength(65);
		expect(decodeBase64Url(pair.privateKey.slice('whsp_sec_'.length))).toHaveLength(102);
		expect(pair.topicId).toHaveLength(22);
		expect(isValidTopicId(pair.topicId)).toBe(true);
		expect(await deriveTopicIdFromPublic(pair.publicKey)).toBe(pair.topicId);
		expect(derivePublicKeyFromSecret(pair.privateKey)).toBe(pair.publicKey);
		expect(decodeSecretKey(pair.privateKey).rawPriv).toHaveLength(32);
	});

	test('topic ids outside the relay alphabet or length are not valid', () => {
		expect(isValidTopicId('short')).toBe(false);
		expect(isValidTopicId('a'.repeat(65))).toBe(false);
		expect(isValidTopicId('has/slash/in/it/x')).toBe(false);
	});

	test('a key with the wrong prefix or size is refused', async () => {
		await expect(deriveTopicIdFromPublic('whsp_sec_AAAA')).rejects.toThrow('Public key must start with whsp_pub_');
		await expect(deriveTopicIdFromPublic('whsp_pub_AAAA')).rejects.toThrow('Invalid P-256 raw public key length: 3');
		expect(() => derivePublicKeyFromSecret('whsp_sec_AgAA')).toThrow('Unsupported secret key format');
	});
});

describe('sealed box', () => {
	test('a sealed payload opens with the secret key', async () => {
		const pair = await generateTopicKeyPair();
		const payload = {
			title: 'Deploy',
			body: 'done',
			tags: ['ci'],
			actions: [{ label: 'Open', url: 'https://example.com' }]
		};
		const ciphertext = await seal(pair.publicKey, payload);
		expect(await open(pair.privateKey, pair.topicId, ciphertext)).toEqual({
			title: 'Deploy',
			body: 'done',
			priority: 3,
			tags: ['ci'],
			click_url: null,
			actions: [{ label: 'Open', url: 'https://example.com' }],
			sent_at_ms: null
		});
	});

	test('two seals of one payload differ', async () => {
		const pair = await generateTopicKeyPair();
		expect(await seal(pair.publicKey, { body: 'x' })).not.toBe(await seal(pair.publicKey, { body: 'x' }));
	});

	test('another topic secret key does not open it', async () => {
		const pair = await generateTopicKeyPair();
		const other = await generateTopicKeyPair();
		const ciphertext = await seal(pair.publicKey, { body: 'x' });
		await expect(open(other.privateKey, pair.topicId, ciphertext)).rejects.toThrow('Topic ID mismatch');
	});

	test('a changed byte anywhere in the envelope is refused', async () => {
		const pair = await generateTopicKeyPair();
		const raw = decodeBase64Url(await seal(pair.publicKey, { body: 'x' }));
		for (const at of [3 + 10, 3 + 65 + 2, raw.length - 1]) {
			const changed = raw.slice();
			changed[at] = (changed[at] ?? 0) ^ 0x01;
			await expect(open(pair.privateKey, pair.topicId, encodeBase64Url(changed))).rejects.toThrow(WhspCryptoError);
		}
	});

	test('an envelope of another version or with a bad ephemeral length is refused', async () => {
		const pair = await generateTopicKeyPair();
		const raw = decodeBase64Url(await seal(pair.publicKey, { body: 'x' }));
		const version = raw.slice();
		version[0] = 2;
		await expect(open(pair.privateKey, pair.topicId, encodeBase64Url(version))).rejects.toThrow(
			'Unsupported envelope version: 2'
		);
		const length = raw.slice();
		length[1] = 0xff;
		await expect(open(pair.privateKey, pair.topicId, encodeBase64Url(length))).rejects.toThrow(
			'Invalid ephemeral public key length'
		);
		await expect(open(pair.privateKey, pair.topicId, 'AQ')).rejects.toThrow('Envelope too short');
	});
});

describe('stored topic keys', () => {
	test('a stored key opens its topic’s messages and never exports', async () => {
		const pair = await generateTopicKeyPair();
		const key = await storedTopicKey(pair.privateKey);
		expect(key.topicId).toBe(pair.topicId);
		const sealed = await seal(pair.publicKey, { title: 'Disk', body: '91% full' });
		expect(await openWithStoredKey(key, pair.topicId, sealed)).toMatchObject({ title: 'Disk', body: '91% full' });
		expect(key.privateKey.extractable).toBe(false);
		await expect(crypto.subtle.exportKey('jwk', key.privateKey)).rejects.toThrow();
	});

	test('a stored key refuses another topic’s message', async () => {
		const [mine, theirs] = [await generateTopicKeyPair(), await generateTopicKeyPair()];
		const key = await storedTopicKey(mine.privateKey);
		const sealed = await seal(theirs.publicKey, { body: 'not yours' });
		await expect(openWithStoredKey(key, theirs.topicId, sealed)).rejects.toThrow(WhspCryptoError);
		await expect(openWithStoredKey(key, mine.topicId, sealed)).rejects.toThrow(WhspCryptoError);
	});
});
