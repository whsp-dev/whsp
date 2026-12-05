import { describe, expect, test } from 'vitest';
import type { PairingLookup } from '$lib/api/client';
import { generatePairingKeyPair } from '$lib/crypto';
import { checkPairing, looksLikePairingKey, pairLinkOf, pairLinkSuffix } from './pairing';

const KEY = `whsp_pair_pub_${'A'.repeat(87)}`;

describe('pairing links', () => {
	test('the code comes from the query and the key from the fragment', () => {
		const url = new URL(`https://whsp.example.com/app/pair?code=abcd-1234#pub=${KEY}`);
		expect(pairLinkOf(url)).toEqual({ code: 'ABCD-1234', cliPublicKey: KEY });
	});

	test('a link cut short keeps the half it has', () => {
		expect(pairLinkOf(new URL('https://whsp.example.com/app/pair?code=ABCD-1234'))).toEqual({
			code: 'ABCD-1234',
			cliPublicKey: null
		});
		expect(pairLinkOf(new URL(`https://whsp.example.com/app/pair#pub=${KEY}`))).toEqual({
			code: null,
			cliPublicKey: KEY
		});
	});

	test('a url without a pairing names none', () => {
		expect(pairLinkOf(new URL('https://whsp.example.com/app/sign-in'), 'pair')).toBeNull();
	});

	test('the suffix carries the code in the query and the key in the fragment under any parameter', () => {
		const link = { code: 'ABCD-1234', cliPublicKey: KEY };
		expect(pairLinkSuffix(link, 'pair')).toBe(`?pair=ABCD-1234#pub=${KEY}`);
		const back = new URL(`https://whsp.example.com/app/sign-in${pairLinkSuffix(link, 'pair')}`);
		expect(pairLinkOf(back, 'pair')).toEqual(link);
	});

	test('only a whole pairing key looks like one', async () => {
		expect(looksLikePairingKey((await generatePairingKeyPair()).publicKey)).toBe(true);
		expect(looksLikePairingKey(KEY.slice(0, -1))).toBe(false);
		expect(looksLikePairingKey(`whsp_pub_${'A'.repeat(87)}`)).toBe(false);
	});
});

describe('checking a pairing', () => {
	const lookup: PairingLookup = {
		pairing_id: 'pair_1',
		user_code: 'ABCD-1234',
		device_name: 'build-box',
		cli_public_key: KEY,
		expires_at_ms: 0,
		status: 'pending'
	};

	test('a pending pairing with the same key is ready', () => {
		expect(checkPairing(lookup, KEY)).toBe('ready');
	});

	test('another key is a mismatch whatever the status', () => {
		expect(checkPairing(lookup, `${KEY.slice(0, -1)}B`)).toBe('mismatch');
		expect(checkPairing({ ...lookup, status: 'approved' }, `${KEY.slice(0, -1)}B`)).toBe('mismatch');
	});

	test('a pairing another tab is approving or approved is taken', () => {
		expect(checkPairing({ ...lookup, status: 'approving' }, KEY)).toBe('taken');
		expect(checkPairing({ ...lookup, status: 'approved' }, KEY)).toBe('taken');
	});
});
