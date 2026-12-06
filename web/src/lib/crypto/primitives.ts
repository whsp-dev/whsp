import { decodeBase64Url, encodeBase64Url } from './base64url';
import { concat, type Bytes } from './bytes';
import { check, WhspCryptoError } from './errors';

// The WebCrypto calls every whsp key and envelope is built from: P-256 ECDH, SHA-256, HKDF-SHA256, PBKDF2-SHA256 and AES-256-GCM
// (96-bit IV, 128-bit tag). Nothing outside crypto.subtle.

export const KEY_BYTES = 32;
const P256 = { name: 'ECDH', namedCurve: 'P-256' } as const;
const IV_BYTES = 12;
const TAG_BYTES = 16;

export async function sha256(data: Bytes): Promise<Bytes> {
	return new Uint8Array(await crypto.subtle.digest('SHA-256', data));
}

/** HKDF-SHA256 of [ikm] to [KEY_BYTES] bytes; an empty [salt] means RFC 5869's zero salt, as in Kotlin. */
export async function hkdf(ikm: Bytes, salt: Bytes, info: Bytes): Promise<Bytes> {
	const key = await crypto.subtle.importKey('raw', ikm, 'HKDF', false, ['deriveBits']);
	const bits = await crypto.subtle.deriveBits({ name: 'HKDF', hash: 'SHA-256', salt, info }, key, KEY_BYTES * 8);
	return new Uint8Array(bits);
}

export async function pbkdf2(password: Bytes, salt: Bytes, iterations: number): Promise<Bytes> {
	const key = await crypto.subtle.importKey('raw', password, 'PBKDF2', false, ['deriveBits']);
	const bits = await crypto.subtle.deriveBits(
		{ name: 'PBKDF2', hash: 'SHA-256', salt, iterations },
		key,
		KEY_BYTES * 8
	);
	return new Uint8Array(bits);
}

/** AES-256-GCM under a fresh random IV: `iv(12) || ciphertext || tag(16)`. */
export async function gcmSeal(keyBytes: Bytes, plaintext: Bytes, aad: Bytes): Promise<Bytes> {
	const key = await importAesKey(keyBytes, 'encrypt');
	const iv = crypto.getRandomValues(new Uint8Array(IV_BYTES));
	const sealed = await crypto.subtle.encrypt({ name: 'AES-GCM', iv, additionalData: aad }, key, plaintext);
	return concat(iv, new Uint8Array(sealed));
}

/** Opens what [gcmSeal] wrote; a wrong key, wrong AAD or any changed byte is a [WhspCryptoError]. */
export async function gcmOpen(keyBytes: Bytes, sealed: Bytes, aad: Bytes): Promise<Bytes> {
	check(sealed.length >= IV_BYTES + TAG_BYTES, 'AES-GCM data too short');
	const key = await importAesKey(keyBytes, 'decrypt');
	const iv = sealed.slice(0, IV_BYTES);
	try {
		const plain = await crypto.subtle.decrypt(
			{ name: 'AES-GCM', iv, additionalData: aad },
			key,
			sealed.slice(IV_BYTES)
		);
		return new Uint8Array(plain);
	} catch (cause) {
		throw new WhspCryptoError('Could not decrypt: wrong key, or the data was changed', { cause });
	}
}

async function importAesKey(keyBytes: Bytes, usage: KeyUsage): Promise<CryptoKey> {
	check(keyBytes.length === KEY_BYTES, `AES key must be ${KEY_BYTES} bytes`);
	return crypto.subtle.importKey('raw', keyBytes, 'AES-GCM', false, [usage]);
}

/** A new P-256 key pair as raw bytes: the 65-byte uncompressed point `0x04 || X || Y` and the 32-byte private scalar. */
export async function generateP256(): Promise<{ rawPub: Bytes; rawPriv: Bytes }> {
	const pair = await crypto.subtle.generateKey(P256, true, ['deriveBits']);
	const rawPub = new Uint8Array(await crypto.subtle.exportKey('raw', pair.publicKey));
	// WebCrypto has no raw export for a private key; the JWK's `d` is the same 32-byte scalar Kotlin writes.
	const { d } = await crypto.subtle.exportKey('jwk', pair.privateKey);
	check(d !== undefined, 'P-256 private key export has no scalar');
	return { rawPub, rawPriv: decodeBase64Url(d) };
}

/** The ECDH shared secret (the 32-byte X coordinate, as Kotlin's provider gives it) of a private and a public P-256 key. */
export async function ecdh(rawPriv: Bytes, ownRawPub: Bytes, peerRawPub: Bytes): Promise<Bytes> {
	return ecdhWithKey(await importPrivate(rawPriv, ownRawPub), peerRawPub);
}

/** [ecdh] with a private key already imported, which may be one that can't be exported (a key kept in IndexedDB). */
export async function ecdhWithKey(privateKey: CryptoKey, peerRawPub: Bytes): Promise<Bytes> {
	const publicKey = await importPublic(peerRawPub);
	return new Uint8Array(await crypto.subtle.deriveBits({ name: 'ECDH', public: publicKey }, privateKey, KEY_BYTES * 8));
}

/**
 * A P-256 private key WebCrypto will use for ECDH but never give back: `exportKey` refuses it, so script on the page can't read
 * the scalar out of it, though the browser keeps it to use again.
 */
export async function importUnexportablePrivate(rawPriv: Bytes, rawPub: Bytes): Promise<CryptoKey> {
	return importPrivate(rawPriv, rawPub);
}

async function importPublic(rawPub: Bytes): Promise<CryptoKey> {
	check(rawPub.length === 65 && rawPub[0] === 0x04, 'Invalid P-256 raw public key');
	try {
		return await crypto.subtle.importKey('raw', rawPub, P256, false, []);
	} catch (cause) {
		throw new WhspCryptoError('Invalid P-256 public key: not a point on the curve', { cause });
	}
}

/**
 * WebCrypto can't import a raw P-256 scalar, so the key goes in as a JWK built from the public point and the scalar; this is why
 * `whsp_sec_` and `whsp_pair_sec_` keys carry the public point too.
 */
async function importPrivate(rawPriv: Bytes, rawPub: Bytes): Promise<CryptoKey> {
	check(rawPriv.length === KEY_BYTES, `Invalid P-256 private key length: ${rawPriv.length}`);
	check(rawPub.length === 65 && rawPub[0] === 0x04, 'Invalid P-256 raw public key');
	const jwk: JsonWebKey = {
		kty: 'EC',
		crv: 'P-256',
		x: encodeBase64Url(rawPub.subarray(1, 33)),
		y: encodeBase64Url(rawPub.subarray(33, 65)),
		d: encodeBase64Url(rawPriv),
		ext: false
	};
	try {
		return await crypto.subtle.importKey('jwk', jwk, P256, false, ['deriveBits']);
	} catch (cause) {
		throw new WhspCryptoError('Invalid P-256 private key', { cause });
	}
}
