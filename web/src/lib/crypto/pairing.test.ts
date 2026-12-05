import { describe, expect, test } from 'vitest';
import { decodeBase64Url } from './base64url';
import { generatePairingKeyPair, normalizeUserCode, openDeviceBundle, sealDeviceBundle } from './index';

const bundle = { account_id: 'acct_1', email: 'a@example.com', token: 'whsp_tok_1', vault_data_key: 'k' };

describe('user codes', () => {
	test('a code with any case and separators becomes xxxx dash xxxx', () => {
		expect(normalizeUserCode('abcd-1234')).toBe('ABCD-1234');
		expect(normalizeUserCode(' ab cd 12 34 ')).toBe('ABCD-1234');
		expect(normalizeUserCode('ABCD1234')).toBe('ABCD-1234');
	});

	test('a code without 8 letters and digits is only trimmed and upper cased', () => {
		expect(normalizeUserCode(' abc-12 ')).toBe('ABC-12');
	});
});

describe('device bundles', () => {
	test('a new pairing key pair has the documented sizes', async () => {
		const pair = await generatePairingKeyPair();
		expect(decodeBase64Url(pair.publicKey.slice('whsp_pair_pub_'.length))).toHaveLength(65);
		expect(decodeBase64Url(pair.privateKey.slice('whsp_pair_sec_'.length))).toHaveLength(102);
	});

	test('a sealed bundle opens with the cli key and the same code', async () => {
		const pair = await generatePairingKeyPair();
		const sealed = await sealDeviceBundle(pair.publicKey, 'abcd-1234', bundle);
		expect(await openDeviceBundle(pair.privateKey, 'ABCD1234', sealed)).toEqual(bundle);
	});

	test('another code or another cli key does not open it', async () => {
		const pair = await generatePairingKeyPair();
		const other = await generatePairingKeyPair();
		const sealed = await sealDeviceBundle(pair.publicKey, 'ABCD-1234', bundle);
		await expect(openDeviceBundle(pair.privateKey, 'ABCD-1235', sealed)).rejects.toThrow('Could not decrypt');
		await expect(openDeviceBundle(other.privateKey, 'ABCD-1234', sealed)).rejects.toThrow('Could not decrypt');
	});

	test('topic keys are not pairing keys', async () => {
		await expect(sealDeviceBundle('whsp_pub_AAAA', 'ABCD-1234', bundle)).rejects.toThrow(
			'Public key must start with whsp_pair_pub_'
		);
		await expect(openDeviceBundle('whsp_sec_AAAA', 'ABCD-1234', 'AQ')).rejects.toThrow(
			'CLI private key must start with whsp_pair_sec_'
		);
	});
});
