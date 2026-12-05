import { decodeBase64Url, encodeBase64Url } from './base64url';
import { concat, readU16, u16, utf8, type Bytes } from './bytes';
import { check } from './errors';
import { generateP256, KEY_BYTES, sha256 } from './primitives';
import { WhspProtocol } from './protocol';

// Topic keys and their text forms (docs/PROTOCOL.md §1):
//   whsp_pub_<b64url(rawPub65)>
//   whsp_sec_<b64url(0x01 || u16(65) || rawPub65 || u16(32) || rawPriv32)>   (also whsp_pair_sec_)
//   topic_id = b64url(SHA-256("whsp-topic-v1:" || rawPub)[0..15])

const TOPIC_DOMAIN = 'whsp-topic-v1:';
const TOPIC_ID_BYTES = 16;
const PUBLIC_KEY_BYTES = 65;
const KEY_PAIR_FORMAT = 1;

/** A topic's key pair, as Kotlin's `TopicKeyPair` (camelCase on the wire too). */
export interface TopicKeyPair {
	topicId: string;
	publicKey: string;
	privateKey: string;
}

/** A raw P-256 key pair: the 65-byte uncompressed point and the 32-byte scalar. */
export interface RawKeyPair {
	rawPub: Bytes;
	rawPriv: Bytes;
}

/** Whether [topicId] is a token the relay routes accept: 16 to 64 of `A-Z a-z 0-9 - _`. */
export function isValidTopicId(topicId: string): boolean {
	return /^[A-Za-z0-9_-]{16,64}$/.test(topicId);
}

export async function generateTopicKeyPair(): Promise<TopicKeyPair> {
	const pair = await generateP256();
	return {
		topicId: await topicIdOf(pair.rawPub),
		publicKey: WhspProtocol.PUB_PREFIX + encodeBase64Url(pair.rawPub),
		privateKey: WhspProtocol.SEC_PREFIX + encodeBase64Url(packKeyPair(pair))
	};
}

export async function deriveTopicIdFromPublic(publicKey: string): Promise<string> {
	return topicIdOf(decodePublicKey(publicKey));
}

export async function deriveTopicIdFromSecret(privateKey: string): Promise<string> {
	return topicIdOf(decodeSecretKey(privateKey).rawPub);
}

export function derivePublicKeyFromSecret(privateKey: string): string {
	return WhspProtocol.PUB_PREFIX + encodeBase64Url(decodeSecretKey(privateKey).rawPub);
}

export async function topicIdOf(rawPub: Bytes): Promise<string> {
	const digest = await sha256(concat(utf8(TOPIC_DOMAIN), rawPub));
	return encodeBase64Url(digest.subarray(0, TOPIC_ID_BYTES));
}

/** The raw point of a `whsp_pub_` key. */
export function decodePublicKey(publicKey: string): Bytes {
	return decodePrefixedPublicKey(publicKey, WhspProtocol.PUB_PREFIX);
}

/** The raw key pair of a `whsp_sec_` key. */
export function decodeSecretKey(privateKey: string): RawKeyPair {
	check(privateKey.startsWith(WhspProtocol.SEC_PREFIX), `Secret key must start with ${WhspProtocol.SEC_PREFIX}`);
	return unpackKeyPair(decodeBase64Url(privateKey.slice(WhspProtocol.SEC_PREFIX.length)));
}

export function decodePrefixedPublicKey(key: string, prefix: string): Bytes {
	check(key.startsWith(prefix), `Public key must start with ${prefix}`);
	const raw = decodeBase64Url(key.slice(prefix.length));
	check(raw.length === PUBLIC_KEY_BYTES, `Invalid P-256 raw public key length: ${raw.length}`);
	return raw;
}

/** `[ver=1][u16 pubLen][rawPub][u16 privLen][rawPriv]`, 102 bytes for P-256: Kotlin's `packKeyPairBytes`. */
export function packKeyPair({ rawPub, rawPriv }: RawKeyPair): Bytes {
	return concat(new Uint8Array([KEY_PAIR_FORMAT]), u16(rawPub.length), rawPub, u16(rawPriv.length), rawPriv);
}

/** The inverse of [packKeyPair]: Kotlin's `unpackKeyPairBytes`, with its checks. */
export function unpackKeyPair(raw: Bytes): RawKeyPair {
	check(raw.length >= 5 && raw[0] === KEY_PAIR_FORMAT, 'Unsupported secret key format');
	const pubLength = readU16(raw, 1);
	const privLengthAt = 3 + pubLength;
	check(privLengthAt + 2 <= raw.length, 'Corrupt secret key blob');
	const end = privLengthAt + 2 + readU16(raw, privLengthAt);
	check(end === raw.length, 'Corrupt secret key length');
	return { rawPub: raw.slice(3, privLengthAt), rawPriv: raw.slice(privLengthAt + 2, end) };
}

/** Checks a 32-byte key and gives its Base64URL text. */
export function encodeKeyBase64Url(key: Bytes): string {
	check(key.length === KEY_BYTES, `Expected ${KEY_BYTES}-byte key, got ${key.length}`);
	return encodeBase64Url(key);
}

/** The 32-byte key [encoded] holds. */
export function decodeKeyBase64Url(encoded: string): Bytes {
	const key = decodeBase64Url(encoded);
	check(key.length === KEY_BYTES, `Expected ${KEY_BYTES}-byte key, got ${key.length}`);
	return key;
}
