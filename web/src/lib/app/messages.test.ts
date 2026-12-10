import { expect, test } from 'vitest';
import { ApiError } from '$lib/api/client';
import { NewerVaultError, WhspCryptoError } from '$lib/crypto';
import { errorMessage, pairingMismatch, pairingTaken, waitFor } from './messages';
import { PairingKeyMismatchError } from './pairing';
import { VaultEditError, WebhookUrlMissingError, WebhookUrlStoppedError, WebhookUrlUnsentError } from './vault';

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

test('a full account says how many topics it may hold and what to do', () => {
	expect(errorMessage(new ApiError(403, 'topic_limit', 'x', null, null, undefined, 5), 'vault')).toBe(
		'This account has 5 topics, the most it can have. Delete one to add another.'
	);
	expect(errorMessage(new ApiError(403, 'topic_limit', 'x', null, null, undefined, 1), 'vault')).toBe(
		'This account has 1 topic, the most it can have. Delete it to add another.'
	);
	// An older server names no cap: the protocol's own.
	expect(errorMessage(new ApiError(403, 'topic_limit', 'x'), 'vault')).toContain('100 topics');
});

test('a paused topic suggests upgrading only where the server sells pro', () => {
	const paused = new ApiError(403, 'topic_disabled', 'x', null, null, undefined, 5);
	expect(errorMessage(paused, 'send', { sellsPro: true })).toContain('Upgrading');
	expect(errorMessage(paused, 'send')).toBe(
		'This topic is paused: your plan takes messages on its 5 oldest topics. Deleting one of those turns on the oldest paused topic.'
	);
});

test('an account with every device it may have says how to free one', () => {
	expect(errorMessage(new ApiError(403, 'device_limit', 'x', null, null, undefined, 3), 'notifications')).toBe(
		'Your account already has 3 devices and browsers getting notifications, the most it can have. Sign out of whsp on one of them, or turn its notifications off, then try again.'
	); // A refusal that names no cap: no number of the client's own.
	expect(errorMessage(new ApiError(403, 'device_limit', 'x'), 'notifications')).toBe(
		'Your account already has as many devices and browsers getting notifications as it can have. Sign out of whsp on one of them, or turn its notifications off, then try again.'
	);
});

test('a day of messages sent says how many and when sending works again', () => {
	expect(errorMessage(new ApiError(403, 'daily_limit', 'x', 11_520, null, undefined, 250), 'send')).toBe(
		'Your topics have sent their 250 messages for today, this account’s daily limit. Sending works again in 3 h 12 min, when the next day starts (UTC).'
	);
	expect(errorMessage(new ApiError(403, 'daily_limit', 'x', null, null, undefined, 1), 'send')).toBe(
		'Your topics have sent their 1 message for today, this account’s daily limit. Sending works again when the next day starts (UTC).'
	);
});

test('a wait reads in seconds then minutes then hours', () => {
	expect([0, 89, 90, 89 * 60, 7_200, 11_520].map(waitFor)).toEqual([
		'1 s',
		'89 s',
		'2 min',
		'89 min',
		'2 h',
		'3 h 12 min'
	]);
});

test('a busy server says to try again', () => {
	expect(errorMessage(new ApiError(503, 'server_busy', 'x'), 'pair')).toBe(
		'The server is busy right now. Try again in a moment.'
	);
});

test('a vault newer than this server’s web says to use the app', () => {
	expect(errorMessage(new NewerVaultError(2), 'sign-in')).toBe(
		'Your topics were saved by a newer whsp than this server’s web. Use the app until the server is updated.'
	);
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

test('the webhook refusals say what happened', () => {
	expect(errorMessage(new ApiError(409, 'wrong_topic_kind', 'x'), 'vault')).toContain('set when it was made');
	expect(errorMessage(new ApiError(400, 'bad_payload', 'title: expected a string'), 'send')).toBe(
		'The webhook refused this message. It needs a title or a message.'
	);
});

test('a webhook topic with no url on this device says how to make one', () => {
	expect(errorMessage(new WebhookUrlMissingError('topic-1'), 'vault')).toBe(
		'This device has no URL for this topic. Make a new one to post here.'
	);
});

test('a webhook url the server no longer takes says so and not that the topic went', () => {
	expect(errorMessage(new WebhookUrlStoppedError('topic-1'), 'vault')).toBe(
		'This URL no longer takes messages: a new one was made on another device.'
	);
});

test('a new url the server has not taken says it is saved and the old one still works', () => {
	const unsent = new WebhookUrlUnsentError('topic-1', new ApiError(503, 'unavailable', 'down'));
	expect(errorMessage(unsent, 'vault')).toBe(
		'The new URL is saved, but the server hasn’t switched to it yet, so the old one still works. It’s sent again when your topics next load.'
	);
});

test('a message too large for a webhook says the webhook cap and not the sealed one', () => {
	const error = new ApiError(413, 'payload_too_large', 'x');
	expect(errorMessage(error, 'send-webhook')).toBe(
		'This message is too large to post to the webhook URL: keep it under 32 KB.'
	);
	expect(errorMessage(error, 'send')).toBe('This message is too large to send: keep it under about 48 KB.');
	expect(errorMessage(new ApiError(429, 'rate_limited', ''), 'send-webhook')).toBe(
		errorMessage(new ApiError(429, 'rate_limited', ''), 'send')
	);
});
