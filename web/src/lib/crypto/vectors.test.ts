import { describe, expect, test } from 'vitest';
import { encodeBase64Url } from './base64url';
import {
	decodeKeyBase64Url,
	decryptVault,
	decryptVaultJson,
	decryptVaultText,
	deriveMasterKeys,
	deriveRecoveryKeys,
	derivePublicKeyFromSecret,
	deriveTopicIdFromPublic,
	deriveTopicIdFromSecret,
	encodeKeyBase64Url,
	encryptVault,
	encryptVaultJson,
	isVaultEditable,
	NewerVaultError,
	open,
	openDeviceBundle,
	openDeviceBundleText,
	openDeviceName,
	openText,
	readVault,
	unwrapVaultDataKey,
	WhspProtocol,
	type DeviceBundlePayload,
	type NotificationPayload,
	type PairingKeyPair,
	type TopicKeyPair,
	type TopicVault,
	type VaultJson
} from './index';
import { encodeDeviceBundle, encodePayload, encodeVault } from './models';
import vectorsJson from '../../../../protocol/test-vectors.json?raw';

// protocol/test-vectors.json is the contract with Kotlin's core: written there (WHSP_UPDATE_VECTORS=1), read here from the repo root,
// never copied. It is imported as text, so the same file reaches Node and the browsers (the `browser` Vitest project runs this in
// Chromium and WebKit). Ciphertexts use random keys and IVs, so they can only be opened, not reproduced; the plaintexts and every
// derived key must match byte for byte, and so must the JSON this side would write for the same values.

interface Vectors {
	version: number;
	topic_vector: { keypair: TopicKeyPair; payload: NotificationPayload; ciphertext: string };
	account_vector: {
		email: string;
		password: string;
		iterations: number;
		auth_key: string;
		password_unlock_key: string;
		recovery_key: string;
		recovery_auth_key: string;
		recovery_unlock_key: string;
		vault_data_key: string;
		password_wrapped_key: string;
		recovery_wrapped_key: string;
		vault: TopicVault;
		encrypted_vault: string;
	};
	pairing_vector: { user_code: string; keypair: PairingKeyPair; bundle: DeviceBundlePayload; sealed_bundle: string };
	unknown_fields_vector: { vault: VaultJson; known_vault: TopicVault; encrypted_vault: string };
	newer_vault_vector: { vault: VaultJson; known_vault: TopicVault; encrypted_vault: string };
	unknown_payload_vector: { payload_json: Record<string, unknown>; payload: NotificationPayload; ciphertext: string };
	device_name_vector: { device_id: string; name: string; sealed_name: string };
	webhook_payload_vector: { payload: NotificationPayload; ciphertext: string };
}

const vectors = JSON.parse(vectorsJson) as Vectors;
const {
	topic_vector: topic,
	account_vector: account,
	pairing_vector: pairing,
	unknown_fields_vector: unknownFields,
	newer_vault_vector: newerVault,
	unknown_payload_vector: unknownPayload,
	device_name_vector: deviceName,
	webhook_payload_vector: webhookPayload
} = vectors;

test('the vectors are protocol version 1', () => {
	expect(vectors.version).toBe(1);
});

describe('topic vector', () => {
	test('the topic id derives from the public key and from the secret key', async () => {
		expect(await deriveTopicIdFromPublic(topic.keypair.publicKey)).toBe(topic.keypair.topicId);
		expect(await deriveTopicIdFromSecret(topic.keypair.privateKey)).toBe(topic.keypair.topicId);
	});

	test('the public key comes back out of the secret key', () => {
		expect(derivePublicKeyFromSecret(topic.keypair.privateKey)).toBe(topic.keypair.publicKey);
	});

	test('the kotlin sealed message opens to the payload', async () => {
		expect(await open(topic.keypair.privateKey, topic.keypair.topicId, topic.ciphertext)).toEqual(topic.payload);
	});

	test('the payload json is byte for byte what kotlin sealed', async () => {
		const plaintext = await openText(topic.keypair.privateKey, topic.keypair.topicId, topic.ciphertext);
		expect(encodePayload(topic.payload)).toBe(plaintext);
	});
});

describe('account vector', () => {
	test('the email and password derive the auth key and the password unlock key', async () => {
		const master = await deriveMasterKeys(account.email, account.password, account.iterations);
		expect(master.authKey).toBe(account.auth_key);
		expect(encodeKeyBase64Url(master.passwordUnlockKey)).toBe(account.password_unlock_key);
	});

	test('the recovery key derives the recovery auth key and the recovery unlock key', async () => {
		const recovery = await deriveRecoveryKeys(account.recovery_key);
		expect(recovery.recoveryAuthKey).toBe(account.recovery_auth_key);
		expect(encodeKeyBase64Url(recovery.recoveryUnlockKey)).toBe(account.recovery_unlock_key);
	});

	test('both wrapped keys unwrap to the vault data key', async () => {
		const vaultDataKey = account.vault_data_key;
		const passwordKey = decodeKeyBase64Url(account.password_unlock_key);
		const recoveryKey = decodeKeyBase64Url(account.recovery_unlock_key);
		const byPassword = await unwrapVaultDataKey(passwordKey, account.password_wrapped_key, 'password');
		const byRecovery = await unwrapVaultDataKey(recoveryKey, account.recovery_wrapped_key, 'recovery');
		expect(encodeBase64Url(byPassword)).toBe(vaultDataKey);
		expect(encodeBase64Url(byRecovery)).toBe(vaultDataKey);
	});

	test('a wrapped key does not unwrap under the other purpose', async () => {
		const passwordKey = decodeKeyBase64Url(account.password_unlock_key);
		await expect(unwrapVaultDataKey(passwordKey, account.password_wrapped_key, 'recovery')).rejects.toThrow(
			'Could not decrypt'
		);
	});

	test('the encrypted vault decrypts to the vault', async () => {
		expect(await decryptVault(decodeKeyBase64Url(account.vault_data_key), account.encrypted_vault)).toEqual(
			account.vault
		);
	});

	test('the vault json is byte for byte what kotlin encrypted', async () => {
		const plaintext = await decryptVaultText(decodeKeyBase64Url(account.vault_data_key), account.encrypted_vault);
		expect(encodeVault(account.vault)).toBe(plaintext);
	});
});

describe('pairing vector', () => {
	test('the kotlin sealed bundle opens to the bundle', async () => {
		expect(await openDeviceBundle(pairing.keypair.privateKey, pairing.user_code, pairing.sealed_bundle)).toEqual(
			pairing.bundle
		);
	});

	test('the bundle json is byte for byte what kotlin sealed', async () => {
		const plaintext = await openDeviceBundleText(pairing.keypair.privateKey, pairing.user_code, pairing.sealed_bundle);
		expect(encodeDeviceBundle(pairing.bundle)).toBe(plaintext);
	});

	test('the user code matches however it is typed', async () => {
		const typed = pairing.user_code.toLowerCase().replace('-', ' ');
		expect(await openDeviceBundle(pairing.keypair.privateKey, typed, pairing.sealed_bundle)).toEqual(pairing.bundle);
	});

	test('another user code does not open the bundle', async () => {
		await expect(openDeviceBundle(pairing.keypair.privateKey, 'WHSP-2027', pairing.sealed_bundle)).rejects.toThrow(
			'Could not decrypt'
		);
	});
});

describe('unknown fields vector', () => {
	const vaultDataKey = () => decodeKeyBase64Url(account.vault_data_key);

	test('the vault decrypts to its json with every field in its place', async () => {
		const json = await decryptVaultJson(vaultDataKey(), unknownFields.encrypted_vault);
		expect(json).toEqual(unknownFields.vault);
		expect(JSON.stringify(json)).toBe(await decryptVaultText(vaultDataKey(), unknownFields.encrypted_vault));
	});

	test('the typed view reads only the fields this version knows', async () => {
		const json = await decryptVaultJson(vaultDataKey(), unknownFields.encrypted_vault);
		expect(readVault(json)).toEqual(unknownFields.known_vault);
		expect(await decryptVault(vaultDataKey(), unknownFields.encrypted_vault)).toEqual(unknownFields.known_vault);
	});

	test('the vault json is written back byte for byte as kotlin encrypted it', async () => {
		const plaintext = await decryptVaultText(vaultDataKey(), unknownFields.encrypted_vault);
		const json = await decryptVaultJson(vaultDataKey(), unknownFields.encrypted_vault);
		const resealed = await encryptVaultJson(vaultDataKey(), json);
		expect(await decryptVaultText(vaultDataKey(), resealed)).toBe(plaintext);
	});
});

describe('newer vault vector', () => {
	const vaultDataKey = () => decodeKeyBase64Url(account.vault_data_key);

	test('the vault is one version past this one', () => {
		expect(newerVault.known_vault.version).toBe(WhspProtocol.VAULT_VERSION + 1);
	});

	test('the vault opens and its topics read like any other', async () => {
		const json = await decryptVaultJson(vaultDataKey(), newerVault.encrypted_vault);
		expect(json).toEqual(newerVault.vault);
		expect(readVault(json)).toEqual(newerVault.known_vault);
		expect(await decryptVault(vaultDataKey(), newerVault.encrypted_vault)).toEqual(newerVault.known_vault);
	});

	test('the vault is never encrypted again', async () => {
		const json = await decryptVaultJson(vaultDataKey(), newerVault.encrypted_vault);
		expect(isVaultEditable(readVault(json))).toBe(false);
		await expect(encryptVaultJson(vaultDataKey(), json)).rejects.toThrow(NewerVaultError);
		await expect(encryptVault(vaultDataKey(), newerVault.known_vault)).rejects.toThrow(NewerVaultError);
	});
});

describe('unknown payload vector', () => {
	test('the sealed json carries fields no client knows yet', async () => {
		const plaintext = await openText(topic.keypair.privateKey, topic.keypair.topicId, unknownPayload.ciphertext);
		expect(JSON.parse(plaintext)).toEqual(unknownPayload.payload_json);
		expect(Object.keys(unknownPayload.payload_json)).toEqual(expect.arrayContaining(['attachments', 'future']));
	});

	test('the payload opens with the known fields and the unknown ones ignored', async () => {
		const opened = await open(topic.keypair.privateKey, topic.keypair.topicId, unknownPayload.ciphertext);
		expect(opened).toEqual(unknownPayload.payload);
		expect(opened).not.toHaveProperty('attachments');
	});
});

describe('webhook payload vector', () => {
	test('what the server seals for a webhook post opens with its via kept', async () => {
		const opened = await open(topic.keypair.privateKey, topic.keypair.topicId, webhookPayload.ciphertext);
		expect(opened).toEqual(webhookPayload.payload);
		expect(opened.via).toBe('webhook');
	});

	test('the payload encodes back to the bytes kotlin sealed', async () => {
		const plaintext = await openText(topic.keypair.privateKey, topic.keypair.topicId, webhookPayload.ciphertext);
		expect(encodePayload(webhookPayload.payload)).toBe(plaintext);
	});
});

describe('device name vector', () => {
	const vaultDataKey = () => decodeKeyBase64Url(account.vault_data_key);

	test('the kotlin sealed name opens to the name', async () => {
		expect(await openDeviceName(vaultDataKey(), deviceName.device_id, deviceName.sealed_name)).toBe(deviceName.name);
	});

	test('the sealed name does not open for another device', async () => {
		await expect(openDeviceName(vaultDataKey(), 'another-device', deviceName.sealed_name)).rejects.toThrow(
			'Could not decrypt'
		);
	});
});
