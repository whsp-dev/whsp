import { decodeBase64Url, encodeBase64Url } from './base64url';
import { fromUtf8, utf8 } from './bytes';
import { openEnvelope, sealEnvelope, type EnvelopeBinding } from './envelope';
import { check } from './errors';
import { decodePrefixedPublicKey, packKeyPair, unpackKeyPair } from './keys';
import { decodeDeviceBundle, encodeDeviceBundle, type DeviceBundlePayload } from './models';
import { generateP256 } from './primitives';
import { WhspProtocol } from './protocol';

// Browser-to-CLI pairing (docs/PROTOCOL.md §5): the CLI makes a one-off key pair, the browser seals the device bundle to it bound
// to the pairing's user code, and the server only ever passes the ciphertext along.

const PAIR_PREFIX = 'whsp-pair-v1:';
const PAIRING_KEY_BYTES = 65;
const LETTER_OR_DIGIT = /^[\p{L}\p{Nd}]$/u;

/** A one-off pairing key pair, as Kotlin's `PairingKeyPair`. */
export interface PairingKeyPair {
	publicKey: string;
	privateKey: string;
}

/**
 * `XXXX-XXXX` from any case and separators when it has 8 letters and digits; otherwise the code trimmed and upper-cased. Like
 * Kotlin's `isLetterOrDigit`, it looks at UTF-16 units one at a time.
 */
export function normalizeUserCode(code: string): string {
	const upper = code.toUpperCase();
	let clean = '';
	for (let i = 0; i < upper.length; i++) {
		const unit = upper.charAt(i);
		if (LETTER_OR_DIGIT.test(unit)) clean += unit;
	}
	return clean.length === 8 ? `${clean.slice(0, 4)}-${clean.slice(4)}` : code.trim().toUpperCase();
}

export async function generatePairingKeyPair(): Promise<PairingKeyPair> {
	const pair = await generateP256();
	return {
		publicKey: WhspProtocol.PAIR_PUB_PREFIX + encodeBase64Url(pair.rawPub),
		privateKey: WhspProtocol.PAIR_SEC_PREFIX + encodeBase64Url(packKeyPair(pair))
	};
}

/** Seals [bundle] to the CLI's [cliPublicKey], bound to [userCode]. */
export async function sealDeviceBundle(
	cliPublicKey: string,
	userCode: string,
	bundle: DeviceBundlePayload
): Promise<string> {
	const cliRawPub = decodePrefixedPublicKey(cliPublicKey, WhspProtocol.PAIR_PUB_PREFIX);
	return sealEnvelope(cliRawPub, bindingFor(userCode), utf8(encodeDeviceBundle(bundle)));
}

export async function openDeviceBundle(
	cliPrivateKey: string,
	userCode: string,
	sealedBundle: string
): Promise<DeviceBundlePayload> {
	return decodeDeviceBundle(await openDeviceBundleText(cliPrivateKey, userCode, sealedBundle));
}

/** [openDeviceBundle] up to the JSON, as the browser wrote it. */
export async function openDeviceBundleText(
	cliPrivateKey: string,
	userCode: string,
	sealedBundle: string
): Promise<string> {
	check(
		cliPrivateKey.startsWith(WhspProtocol.PAIR_SEC_PREFIX),
		`CLI private key must start with ${WhspProtocol.PAIR_SEC_PREFIX}`
	);
	const cli = unpackKeyPair(decodeBase64Url(cliPrivateKey.slice(WhspProtocol.PAIR_SEC_PREFIX.length)));
	check(cli.rawPub.length === PAIRING_KEY_BYTES, `Invalid CLI pairing public key length: ${cli.rawPub.length}`);
	check(cli.rawPriv.length === 32, `Invalid CLI pairing private key length: ${cli.rawPriv.length}`);
	const plain = await openEnvelope(cli, bindingFor(userCode), sealedBundle, (n) => n === PAIRING_KEY_BYTES);
	return fromUtf8(plain);
}

function bindingFor(userCode: string): EnvelopeBinding {
	const code = normalizeUserCode(userCode);
	return { infoPrefix: utf8(`${PAIR_PREFIX}${code}:`), aad: utf8(PAIR_PREFIX + code) };
}
