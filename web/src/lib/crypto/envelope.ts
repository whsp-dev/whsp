import { decodeBase64Url, encodeBase64Url } from './base64url';
import { concat, readU16, u16, type Bytes } from './bytes';
import { check } from './errors';
import type { RawKeyPair } from './keys';
import { ecdh, ecdhWithKey, gcmOpen, gcmSeal, generateP256, hkdf } from './primitives';
import { WhspProtocol } from './protocol';

// The envelope topic messages and pairing bundles share (docs/PROTOCOL.md §2 and §5): a fresh ephemeral P-256 key, ECDH with the
// recipient, HKDF-SHA256(salt = recipientRawPub, info = infoPrefix || ephRawPub) to an AES-256-GCM key, and
//   0x01 || u16_be(len(ephRawPub)) || ephRawPub || iv(12) || ciphertext || tag(16)
// in Base64URL. Only infoPrefix and the AAD differ between the two uses.

export interface EnvelopeBinding {
	/** HKDF info before the ephemeral key: `whsp-v1:<topicId>:` or `whsp-pair-v1:<userCode>:`. */
	infoPrefix: Bytes;
	/** AES-GCM additional data: `whsp-v1:<topicId>` or `whsp-pair-v1:<userCode>`. */
	aad: Bytes;
}

export async function sealEnvelope(
	recipientRawPub: Bytes,
	binding: EnvelopeBinding,
	plaintext: Bytes
): Promise<string> {
	const ephemeral = await generateP256();
	const shared = await ecdh(ephemeral.rawPriv, ephemeral.rawPub, recipientRawPub);
	const key = await hkdf(shared, recipientRawPub, concat(binding.infoPrefix, ephemeral.rawPub));
	const sealed = await gcmSeal(key, plaintext, binding.aad);
	const version = new Uint8Array([WhspProtocol.VERSION]);
	return encodeBase64Url(concat(version, u16(ephemeral.rawPub.length), ephemeral.rawPub, sealed));
}

/** A recipient whose private key is already imported (and may not be exportable): its public point and the key. */
export interface ImportedKeyPair {
	rawPub: Bytes;
	privateKey: CryptoKey;
}

/**
 * Opens a [sealEnvelope] for [recipient]. [ephemeralLengthOk] is the caller's bound on the ephemeral key's stated length, which
 * Kotlin checks before decoding the key (32 to 256 for topic messages, exactly 65 for pairing bundles).
 */
export async function openEnvelope(
	recipient: RawKeyPair | ImportedKeyPair,
	binding: EnvelopeBinding,
	envelope: string,
	ephemeralLengthOk: (length: number) => boolean
): Promise<Bytes> {
	const raw = decodeBase64Url(envelope);
	check(raw.length >= 4, 'Envelope too short');
	check(raw[0] === WhspProtocol.VERSION, `Unsupported envelope version: ${raw[0] ?? 0}`);
	const ephLength = readU16(raw, 1);
	check(
		ephemeralLengthOk(ephLength) && 3 + ephLength < raw.length,
		`Invalid ephemeral public key length: ${ephLength}`
	);
	const ephRawPub = raw.slice(3, 3 + ephLength);
	const shared =
		'privateKey' in recipient
			? await ecdhWithKey(recipient.privateKey, ephRawPub)
			: await ecdh(recipient.rawPriv, recipient.rawPub, ephRawPub);
	const key = await hkdf(shared, recipient.rawPub, concat(binding.infoPrefix, ephRawPub));
	return gcmOpen(key, raw.slice(3 + ephLength), binding.aad);
}
