import { decodeBase64Url, encodeBase64Url } from './base64url';
import { WhspProtocol } from './protocol';
import { sha256 } from './primitives';

// A webhook topic's token (docs/PROTOCOL.md §1), as core's `WhspCrypto` makes and checks it. The client makes it and saves it in
// the vault before the server hears of it, so a failed call never loses a URL.

/** Base64URL of [WhspProtocol.WEBHOOK_TOKEN_BYTES] bytes, without padding. */
const TOKEN_CHARS = 43;

/** A new webhook token: [WhspProtocol.HOOK_PREFIX] and Base64URL of 32 random bytes. */
export function newWebhookToken(): string {
	const bytes = crypto.getRandomValues(new Uint8Array(WhspProtocol.WEBHOOK_TOKEN_BYTES));
	return WhspProtocol.HOOK_PREFIX + encodeBase64Url(bytes);
}

/** Whether [token] is one [newWebhookToken] could have made: the prefix, then exactly 32 bytes in Base64URL, spelt one way. */
export function isValidWebhookToken(token: string): boolean {
	if (!token.startsWith(WhspProtocol.HOOK_PREFIX)) return false;
	const encoded = token.slice(WhspProtocol.HOOK_PREFIX.length);
	if (encoded.length !== TOKEN_CHARS) return false;
	try {
		// The decoder refuses anything outside Base64URL and a last character with stray bits.
		return decodeBase64Url(encoded).length === WhspProtocol.WEBHOOK_TOKEN_BYTES;
	} catch {
		return false;
	}
}

/**
 * What the server keeps of a webhook token and lists for the account: Base64URL (no padding) of SHA-256 of [token]'s UTF-8 bytes.
 * A client compares it with the hash of its vault's token to find one the server never heard of.
 */
export async function webhookTokenHash(token: string): Promise<string> {
	return encodeBase64Url(await sha256(new TextEncoder().encode(token)));
}
