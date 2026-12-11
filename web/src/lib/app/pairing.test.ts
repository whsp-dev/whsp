import { describe, expect, test } from 'vitest';
import type { PairingLookup } from '$lib/api/client';
import { generatePairingKeyPair } from '$lib/crypto';
import { checkPairing, looksLikePairingKey, pairLinkOf, pairLinkSuffix } from './pairing';

const KEY = `whsp_pair_pub_${'A'.repeat(87)}`;

describe('pairing links', () => {
	test('the code comes from the query and the key and name from the fragment', () => {
		const url = new URL(`https://whsp.example.com/app/pair?code=abcd-1234#pub=${KEY}&name=build%20box`);
		expect(pairLinkOf(url)).toEqual({ code: 'ABCD-1234', cliPublicKey: KEY, deviceName: 'build box' });
	});

	test('a link cut short keeps the parts it has', () => {
		expect(pairLinkOf(new URL('https://whsp.example.com/app/pair?code=ABCD-1234'))).toEqual({
			code: 'ABCD-1234',
			cliPublicKey: null,
			deviceName: null
		});
		expect(pairLinkOf(new URL(`https://whsp.example.com/app/pair#pub=${KEY}`))).toEqual({
			code: null,
			cliPublicKey: KEY,
			deviceName: null
		});
	});

	test('a name the cli encoded reads back whole', () => {
		// cli/src/nativeTest/kotlin/dev/whsp/cli/LoginTest.kt checks the cli writes this fragment for this name.
		const url = new URL(
			`https://whsp.example.com/app/pair?code=ABCD-EFGH#pub=${KEY}&name=a%26b%20%23c%2Bd%25%20%C3%A9`
		);
		const link = pairLinkOf(url);
		expect(link?.deviceName).toBe('a&b #c+d% é');
		if (link === null) return;
		const back = new URL(`https://whsp.example.com/app/sign-in${pairLinkSuffix(link, 'pair')}`);
		expect(pairLinkOf(back, 'pair')?.deviceName).toBe('a&b #c+d% é');
	});

	test('a name loses its control characters and stops at the length the cli allows', () => {
		const name = (raw: string) =>
			pairLinkOf(new URL(`https://whsp.example.com/app/pair?code=ABCD-1234#pub=${KEY}&name=${raw}`))?.deviceName;
		expect(name('%20lap%07top%0A')).toBe('laptop');
		expect(name('%0A%20')).toBeNull();
		expect(name('工'.repeat(70))).toBe('工'.repeat(64));
	});

	test('a url without a pairing names none', () => {
		expect(pairLinkOf(new URL('https://whsp.example.com/app/sign-in'), 'pair')).toBeNull();
	});

	test('the suffix carries the code in the query and the key and name in the fragment under any parameter', () => {
		const link = { code: 'ABCD-1234', cliPublicKey: KEY, deviceName: 'build box' };
		expect(pairLinkSuffix(link, 'pair')).toBe(`?pair=ABCD-1234#pub=${KEY}&name=build+box`);
		const back = new URL(`https://whsp.example.com/app/sign-in${pairLinkSuffix(link, 'pair')}`);
		expect(pairLinkOf(back, 'pair')).toEqual(link);
		expect(pairLinkSuffix({ ...link, deviceName: null })).toBe(`?code=ABCD-1234#pub=${KEY}`);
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
