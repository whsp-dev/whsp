import { expect, test } from 'vitest';
import { ApiError } from '$lib/api/client';
import { NewerVaultError, WhspCryptoError } from '$lib/crypto';
import { errorMessage, newerVault, pairingMismatch, pairingTaken } from './messages';
import { PairingKeyMismatchError } from './pairing';
import { VaultEditError } from './vault';

test('the message comes from the code and never from the server text', () => {
	const error = new ApiError(401, 'invalid_credentials', 'anything the server says');
	expect(errorMessage(error, 'sign-in')).toBe('That email and password don’t match an account.');
});

test('a wrong password when deleting the account says nothing was deleted', () => {
	const error = new ApiError(401, 'invalid_credentials', 'Wrong password');
	expect(errorMessage(error, 'delete-account')).toBe('That isn’t your password, so nothing was deleted.');
});

test('a rate limit says how long to wait', () => {
	expect(errorMessage(new ApiError(429, 'rate_limited', '', 42), 'sign-in')).toBe(
		'Too many attempts. Try again in 42 s.'
	);
	expect(errorMessage(new ApiError(429, 'rate_limited', '', 600), 'recover')).toBe(
		'Too many attempts. Try again in 10 min.'
	);
	expect(errorMessage(new ApiError(429, 'rate_limited', ''), 'sign-in')).toBe(
		'Too many attempts. Wait a moment and try again.'
	);
});

test('a full account says how many topics it holds and what to do', () => {
	expect(errorMessage(new ApiError(403, 'topic_limit', 'anything the server says'), 'vault')).toBe(
		'This account has 100 topics, the most it can hold. Delete one to add another.'
	);
});

test('a busy server says to try again', () => {
	expect(errorMessage(new ApiError(503, 'server_busy', 'x'), 'pair')).toBe(
		'The server is busy right now. Try again in a moment.'
	);
});

test('a vault a newer version wrote says to update whsp', () => {
	expect(errorMessage(new VaultEditError('newer_vault'), 'vault')).toBe(newerVault());
	expect(errorMessage(new NewerVaultError(2), 'vault')).toBe(newerVault());
	expect(newerVault()).toMatch(/update whsp/);
});

test('an unknown code falls back to its status with the request id', () => {
	expect(errorMessage(new ApiError(503, 'new_trouble', 'x', null, 'req-1'), 'vault')).toBe(
		'The server ran into a problem (request req-1). Try again shortly.'
	);
	expect(errorMessage(new ApiError(403, 'new_limit', 'x'), 'vault')).toBe('The server refused this: new_limit.');
});

test('a key that will not open means a bad recovery key only while recovering', () => {
	const error = new WhspCryptoError('Invalid recovery key length: 3');
	expect(errorMessage(error, 'recover')).toMatch(/^That isn’t a whsp recovery key/);
	expect(errorMessage(error, 'sign-in')).toBe('Your vault couldn’t be decrypted on this device.');
});

test('a refused topic name says what to change', () => {
	expect(errorMessage(new VaultEditError('taken'), 'vault')).toBe('You already have a topic with that name.');
});

test('pairing refusals say what happened and that the terminal needs a new code', () => {
	expect(errorMessage(new ApiError(404, 'not_found', 'x'), 'pair')).toBe(
		'This code has expired or was already used: codes last 10 minutes and work once. Run whsp login again for a new code.'
	);
	expect(errorMessage(new ApiError(409, 'pairing_taken', 'x'), 'pair')).toBe(pairingTaken());
	expect(errorMessage(new PairingKeyMismatchError(), 'pair')).toBe(pairingMismatch());
});

test('not found outside a pairing falls back to its status', () => {
	expect(errorMessage(new ApiError(404, 'not_found', 'x'), 'vault')).toBe('The server refused this: not_found.');
});
