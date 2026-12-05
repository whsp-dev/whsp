import type { Bytes } from './bytes';
import { WhspCryptoError } from './errors';

// Base64URL without padding, as Kotlin's `Base64.UrlSafe.withPadding(ABSENT)` writes it. Decoding is strict, like Kotlin's: no
// padding, nothing outside the alphabet, and the unused bits of the last character must be zero, so every value has one spelling.

const ALPHABET = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';
const VALUES = new Map(Array.from({ length: 64 }, (_, value) => [ALPHABET.charAt(value), value]));

export function encodeBase64Url(bytes: Uint8Array): string {
	let out = '';
	for (let i = 0; i < bytes.length; i += 3) {
		const a = bytes[i] ?? 0;
		const b = bytes[i + 1] ?? 0;
		const c = bytes[i + 2] ?? 0;
		const left = bytes.length - i;
		out += ALPHABET.charAt(a >> 2) + ALPHABET.charAt(((a & 0x03) << 4) | (b >> 4));
		if (left > 1) out += ALPHABET.charAt(((b & 0x0f) << 2) | (c >> 6));
		if (left > 2) out += ALPHABET.charAt(c & 0x3f);
	}
	return out;
}

export function decodeBase64Url(text: string): Bytes {
	if (text.length % 4 === 1) throw new WhspCryptoError('Invalid Base64URL length');
	const out = new Uint8Array(Math.floor((text.length * 3) / 4));
	let bits = 0;
	let buffer = 0;
	let at = 0;
	for (let i = 0; i < text.length; i++) {
		const value = VALUES.get(text.charAt(i));
		if (value === undefined) throw new WhspCryptoError('Invalid Base64URL character');
		buffer = ((buffer << 6) | value) & 0xfff;
		bits += 6;
		if (bits >= 8) {
			bits -= 8;
			out[at++] = (buffer >> bits) & 0xff;
		}
	}
	if ((buffer & ((1 << bits) - 1)) !== 0) throw new WhspCryptoError('Invalid Base64URL: the pad bits must be zero');
	return out;
}
