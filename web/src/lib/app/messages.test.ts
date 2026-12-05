import { expect, test } from 'vitest';
import { ApiError } from '$lib/api/client';
import { WhspCryptoError } from '$lib/crypto';
import { errorMessage } from './messages';
import { VaultEditError } from './vault';

test('the message comes from the code and never from the server text', () => {
	const error = new ApiError(401, 'invalid_credentials', 'anything the server says');
	expect(errorMessage(error, 'sign-in')).toBe('That email and password don’t match an account.');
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

test('an unknown code falls back to its status with the request id', () => {
	expect(errorMessage(new ApiError(503, 'server_busy', 'x', null, 'req-1'), 'vault')).toBe(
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
