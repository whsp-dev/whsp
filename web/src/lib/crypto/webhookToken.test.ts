import { describe, expect, it } from 'vitest';
import { WhspProtocol } from './protocol';
import { isValidWebhookToken, newWebhookToken, webhookTokenHash } from './webhookToken';

// The example in docs/PROTOCOL.md §1: the token of bytes 0 to 31, and the hash the server lists for it.
const EXAMPLE = 'whsp_hook_AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8';
const EXAMPLE_HASH = '_3Ud1-gUaIjiIb6hl3rYTrRB1ePPzFmRcsOgR0aCXeE';

describe('webhook tokens', () => {
	it('hashes the protocol example to the hash it gives', async () => {
		expect(await webhookTokenHash(EXAMPLE)).toBe(EXAMPLE_HASH);
	});

	it('makes a new valid token each time', () => {
		const a = newWebhookToken();
		const b = newWebhookToken();
		expect(a.startsWith(WhspProtocol.HOOK_PREFIX)).toBe(true);
		expect(a).toHaveLength(WhspProtocol.HOOK_PREFIX.length + 43);
		expect(isValidWebhookToken(a)).toBe(true);
		expect(a).not.toBe(b);
	});

	it('takes only the prefix and 32 bytes spelt one way', () => {
		expect(isValidWebhookToken(EXAMPLE)).toBe(true);
		expect(isValidWebhookToken(EXAMPLE.slice(WhspProtocol.HOOK_PREFIX.length))).toBe(false);
		expect(isValidWebhookToken('whsp_tok_' + EXAMPLE.slice(WhspProtocol.HOOK_PREFIX.length))).toBe(false);
		expect(isValidWebhookToken(EXAMPLE.slice(0, -1))).toBe(false);
		expect(isValidWebhookToken(EXAMPLE + 'A')).toBe(false);
		// The last character carries 2 stray bits: "f" sets them, which would give the same bytes a second spelling.
		expect(isValidWebhookToken(EXAMPLE.slice(0, -1) + 'f')).toBe(false);
		expect(isValidWebhookToken(EXAMPLE.slice(0, -1) + '=')).toBe(false);
	});
});
