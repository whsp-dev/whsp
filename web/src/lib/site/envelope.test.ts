import { describe, expect, it } from 'vitest';
import { generateTopicKeyPair, seal } from '$lib/crypto';
import { decodeBase64Url } from '$lib/crypto/base64url';
import { envelopeParts, revealParts } from './envelope';

describe('envelopeParts', () => {
	it('splits a real sealed message into its five parts', async () => {
		const topic = await generateTopicKeyPair();
		const envelope = decodeBase64Url(await seal(topic.publicKey, { body: 'backup finished' }));
		const parts = envelopeParts(envelope);
		expect(parts.map((p) => p.kind)).toEqual(['header', 'key', 'nonce', 'ciphertext', 'tag']);
		expect(parts.map((p) => p.hex.length / 2)).toEqual([3, 65, 12, envelope.length - 3 - 65 - 12 - 16, 16]);
		expect(parts[0]?.hex).toBe('010041');
		expect(parts.map((p) => p.hex).join('')).toBe(
			Array.from(envelope, (b) => b.toString(16).padStart(2, '0')).join('')
		);
	});

	it('shows an envelope too short for its parts as one run of ciphertext', () => {
		expect(envelopeParts(new Uint8Array([1, 0, 65, 7]))).toEqual([{ kind: 'ciphertext', hex: '01004107' }]);
	});
});

describe('revealParts', () => {
	const parts = [
		{ kind: 'header', hex: '010041' },
		{ kind: 'tag', hex: 'abcd' }
	] as const;

	it('keeps the first digits real and the rest noise', () => {
		expect(revealParts(parts, 4, () => 0)).toEqual([
			{ kind: 'header', hex: '010000' },
			{ kind: 'tag', hex: '0000' }
		]);
	});

	it('shows every digit once all are revealed', () => {
		expect(revealParts(parts, 10, () => 0.5)).toEqual(parts);
	});
});
