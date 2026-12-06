import { fromUtf8, utf8 } from './bytes';
import { openEnvelope, sealEnvelope, type EnvelopeBinding, type ImportedKeyPair } from './envelope';
import { check } from './errors';
import { decodePublicKey, decodeSecretKey, topicIdOf } from './keys';
import { decodePayload, encodePayload, type NotificationInput, type NotificationPayload } from './models';
import { importUnexportablePrivate } from './primitives';

// Topic messages (docs/PROTOCOL.md §2): sealed to a `whsp_pub_` key, bound to its topic id; only the `whsp_sec_` key opens them.

const AAD_PREFIX = 'whsp-v1:';

const bindingFor = (topicId: string): EnvelopeBinding => ({
	infoPrefix: utf8(`${AAD_PREFIX}${topicId}:`),
	aad: utf8(AAD_PREFIX + topicId)
});

/** Seals [payload] for whoever holds the secret key of [publicKey]. */
export async function seal(publicKey: string, payload: NotificationInput): Promise<string> {
	return sealText(publicKey, encodePayload(payload));
}

/** Opens a message sealed to [privateKey]'s topic; [topicId] must be that topic's. */
export async function open(privateKey: string, topicId: string, ciphertext: string): Promise<NotificationPayload> {
	return decodePayload(await openText(privateKey, topicId, ciphertext));
}

/** [seal] for JSON already written. */
export async function sealText(publicKey: string, json: string): Promise<string> {
	const recipientRawPub = decodePublicKey(publicKey);
	return sealEnvelope(recipientRawPub, bindingFor(await topicIdOf(recipientRawPub)), utf8(json));
}

/** [open] up to the decrypted JSON, as the sender wrote it. */
export async function openText(privateKey: string, topicId: string, ciphertext: string): Promise<string> {
	const recipient = decodeSecretKey(privateKey);
	const expected = await topicIdOf(recipient.rawPub);
	check(topicId === expected, `Topic ID mismatch: expected ${expected}, got ${topicId}`);
	const plain = await openEnvelope(recipient, bindingFor(topicId), ciphertext, (n) => n >= 32 && n <= 256);
	return fromUtf8(plain);
}

/**
 * A topic's secret key made into one WebCrypto will use but never export, with its topic id: what a browser that shows message
 * content in its notifications keeps in IndexedDB (docs/ARCHITECTURE.md, Security model 8), so its service worker can open them.
 */
export interface StoredTopicKey extends ImportedKeyPair {
	topicId: string;
}

export async function storedTopicKey(privateKey: string): Promise<StoredTopicKey> {
	const pair = decodeSecretKey(privateKey);
	try {
		return {
			topicId: await topicIdOf(pair.rawPub),
			rawPub: pair.rawPub,
			privateKey: await importUnexportablePrivate(pair.rawPriv, pair.rawPub)
		};
	} finally {
		pair.rawPriv.fill(0);
	}
}

/** [open] with a [StoredTopicKey]: the message must be its topic's. */
export async function openWithStoredKey(
	key: StoredTopicKey,
	topicId: string,
	ciphertext: string
): Promise<NotificationPayload> {
	check(topicId === key.topicId, `Topic ID mismatch: expected ${key.topicId}, got ${topicId}`);
	const plain = await openEnvelope(key, bindingFor(topicId), ciphertext, (n) => n >= 32 && n <= 256);
	return decodePayload(fromUtf8(plain));
}
