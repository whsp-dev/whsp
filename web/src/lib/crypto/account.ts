import { decodeBase64Url, encodeBase64Url } from './base64url';
import { fromUtf8, randomBytes, utf8, type Bytes } from './bytes';
import { check, NewerVaultError } from './errors';
import { encodeKeyBase64Url } from './keys';
import {
	decodeVault,
	encodeVault,
	parseVaultJson,
	vaultVersion,
	type TopicVault,
	type TopicVaultInput,
	type VaultJson
} from './models';
import { gcmOpen, gcmSeal, hkdf, KEY_BYTES, pbkdf2 } from './primitives';
import { WhspProtocol } from './protocol';

// Zero-knowledge accounts (docs/PROTOCOL.md §4): everything here runs in the browser. The server only ever gets `auth_key`,
// `recovery_auth_key` and the wrapped or encrypted blobs; the unlock keys and `vault_data_key` never leave the client.

const KDF_SALT_PREFIX = 'whsp-kdf-v1:';
const AUTH_INFO = 'whsp-auth-v1';
const VAULT_UNLOCK_INFO = 'whsp-vault-v1';
const RECOVERY_AUTH_INFO = 'whsp-recovery-auth-v1';
const RECOVERY_WRAP_INFO = 'whsp-recovery-wrap-v1';
const WRAP_AAD_PREFIX = 'whsp-wrap-v1:';
const VAULT_AAD = 'whsp-vault-v1';
const DEVICE_NAME_AAD_PREFIX = 'whsp-device-name-v1:';
const NO_SALT = new Uint8Array(0);

/** What `vault_data_key` is wrapped for: the password's unlock key or the recovery key's. */
export type WrapPurpose = 'password' | 'recovery';

export interface DerivedMasterKeys {
	/** Sent to the server (over TLS) to sign in. */
	authKey: string;
	/** Unwraps `password_wrapped_key`; never leaves the client. */
	passwordUnlockKey: Bytes;
}

export interface DerivedRecoveryKeys {
	/** Sent to the server to prove the recovery key. */
	recoveryAuthKey: string;
	/** Unwraps `recovery_wrapped_key`; never leaves the client. */
	recoveryUnlockKey: Bytes;
}

/** `lowercase(trim(email))`, the form the KDF salt and the server use. */
export function normalizeEmail(email: string): string {
	return email.trim().toLowerCase();
}

/** PBKDF2-SHA256(password, "whsp-kdf-v1:" || email, [iterations]) to a master key, then HKDF to the auth and unlock keys. */
export async function deriveMasterKeys(
	email: string,
	password: string,
	iterations: number = WhspProtocol.PBKDF2_ITERATIONS
): Promise<DerivedMasterKeys> {
	check(Number.isSafeInteger(iterations) && iterations > 0, 'PBKDF2 iterations must be positive');
	const normalized = normalizeEmail(email);
	check(normalized !== '', 'Email cannot be blank');
	check(password !== '', 'Password cannot be blank');
	const masterKey = await pbkdf2(utf8(password), utf8(KDF_SALT_PREFIX + normalized), iterations);
	return {
		authKey: encodeBase64Url(await hkdf(masterKey, NO_SALT, utf8(AUTH_INFO))),
		passwordUnlockKey: await hkdf(masterKey, NO_SALT, utf8(VAULT_UNLOCK_INFO))
	};
}

export function generateVaultDataKey(): Bytes {
	return randomBytes(KEY_BYTES);
}

/** A new one-time recovery key, `whsp_rec_<32 random bytes>`, shown to the person once. */
export function generateRecoveryKey(): string {
	return WhspProtocol.REC_PREFIX + encodeKeyBase64Url(randomBytes(KEY_BYTES));
}

export async function deriveRecoveryKeys(recoveryKey: string): Promise<DerivedRecoveryKeys> {
	const trimmed = recoveryKey.trim();
	check(trimmed.startsWith(WhspProtocol.REC_PREFIX), `Recovery key must start with ${WhspProtocol.REC_PREFIX}`);
	const raw = decodeBase64Url(trimmed.slice(WhspProtocol.REC_PREFIX.length));
	check(raw.length === KEY_BYTES, `Invalid recovery key length: ${raw.length}`);
	return {
		recoveryAuthKey: encodeBase64Url(await hkdf(raw, NO_SALT, utf8(RECOVERY_AUTH_INFO))),
		recoveryUnlockKey: await hkdf(raw, NO_SALT, utf8(RECOVERY_WRAP_INFO))
	};
}

/** AES-256-GCM of the 32-byte [vaultDataKey] under [wrappingKey], AAD `whsp-wrap-v1:<purpose>`. */
export async function wrapVaultDataKey(wrappingKey: Bytes, vaultDataKey: Bytes, purpose: WrapPurpose): Promise<string> {
	check(vaultDataKey.length === KEY_BYTES, `Vault data key must be ${KEY_BYTES} bytes`);
	return encodeBase64Url(await gcmSeal(wrappingKey, vaultDataKey, utf8(WRAP_AAD_PREFIX + purpose)));
}

export async function unwrapVaultDataKey(wrappingKey: Bytes, wrappedKey: string, purpose: WrapPurpose): Promise<Bytes> {
	const key = await gcmOpen(wrappingKey, decodeBase64Url(wrappedKey), utf8(WRAP_AAD_PREFIX + purpose));
	check(key.length === KEY_BYTES, 'Invalid unwrapped vault data key size');
	return key;
}

/**
 * The topic vault's JSON under AES-256-GCM with [vaultDataKey], AAD `whsp-vault-v1`. Throws [NewerVaultError] for a vault newer than
 * this client knows, which it never writes.
 */
export async function encryptVault(vaultDataKey: Bytes, vault: TopicVaultInput): Promise<string> {
	const version = vault.version ?? WhspProtocol.VAULT_VERSION;
	if (version > WhspProtocol.VAULT_VERSION) throw new NewerVaultError(version);
	return encodeBase64Url(await gcmSeal(vaultDataKey, utf8(encodeVault(vault)), utf8(VAULT_AAD)));
}

export async function decryptVault(vaultDataKey: Bytes, encryptedVault: string): Promise<TopicVault> {
	return decodeVault(await decryptVaultText(vaultDataKey, encryptedVault));
}

/**
 * [encryptVault] of a vault given as its JSON object, written as it is: what a client that changed part of it saves. Refuses a newer
 * vault likewise.
 */
export async function encryptVaultJson(vaultDataKey: Bytes, vault: VaultJson): Promise<string> {
	const version = vaultVersion(vault);
	if (version > WhspProtocol.VAULT_VERSION) throw new NewerVaultError(version);
	return encodeBase64Url(await gcmSeal(vaultDataKey, utf8(JSON.stringify(vault)), utf8(VAULT_AAD)));
}

/** [decryptVault] to the vault's JSON object, every field kept. */
export async function decryptVaultJson(vaultDataKey: Bytes, encryptedVault: string): Promise<VaultJson> {
	return parseVaultJson(await decryptVaultText(vaultDataKey, encryptedVault));
}

/** [decryptVault] up to the JSON, as it was written. */
export async function decryptVaultText(vaultDataKey: Bytes, encryptedVault: string): Promise<string> {
	return fromUtf8(await gcmOpen(vaultDataKey, decodeBase64Url(encryptedVault), utf8(VAULT_AAD)));
}

/**
 * Seals a device's [name] under [vaultDataKey] for `sealed_name` (docs/PROTOCOL.md §4, Devices): AES-256-GCM, bound to [deviceId]
 * by its associated data, so the server can't move one device's name onto another. Only the account's devices read it. [name] is 1
 * to [WhspProtocol.MAX_DEVICE_NAME_LENGTH] UTF-16 code units, a string's `length`.
 */
export async function sealDeviceName(vaultDataKey: Bytes, deviceId: string, name: string): Promise<string> {
	check(vaultDataKey.length === KEY_BYTES, `Vault data key must be ${KEY_BYTES} bytes`);
	check(
		name.length >= 1 && name.length <= WhspProtocol.MAX_DEVICE_NAME_LENGTH,
		`A device name is 1 to ${WhspProtocol.MAX_DEVICE_NAME_LENGTH} characters`
	);
	return encodeBase64Url(await gcmSeal(vaultDataKey, utf8(name), utf8(DEVICE_NAME_AAD_PREFIX + deviceId)));
}

/** Opens a `sealed_name` [sealDeviceName] made for [deviceId]; throws when it was sealed for another device or another key. */
export async function openDeviceName(vaultDataKey: Bytes, deviceId: string, sealedName: string): Promise<string> {
	check(vaultDataKey.length === KEY_BYTES, `Vault data key must be ${KEY_BYTES} bytes`);
	return fromUtf8(await gcmOpen(vaultDataKey, decodeBase64Url(sealedName), utf8(DEVICE_NAME_AAD_PREFIX + deviceId)));
}
