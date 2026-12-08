import { describe, expect, test } from 'vitest';
import { decodeBase64Url } from './base64url';
import {
	decryptVault,
	deriveMasterKeys,
	deriveRecoveryKeys,
	encryptVault,
	generateRecoveryKey,
	generateVaultDataKey,
	normalizeEmail,
	openDeviceName,
	sealDeviceName,
	unwrapVaultDataKey,
	wrapVaultDataKey
} from './index';

// Few iterations keep these fast; the vectors test runs the real 600,000.
const ITERATIONS = 1_000;

describe('master keys', () => {
	test('the email is trimmed and lower cased before it salts the kdf', async () => {
		expect(normalizeEmail('  Alice@Example.COM ')).toBe('alice@example.com');
		const a = await deriveMasterKeys('Alice@Example.com', 'pw', ITERATIONS);
		const b = await deriveMasterKeys(' alice@example.com', 'pw', ITERATIONS);
		expect(a.authKey).toBe(b.authKey);
	});

	test('the auth key and the unlock key are different keys', async () => {
		const keys = await deriveMasterKeys('a@example.com', 'pw', ITERATIONS);
		expect(decodeBase64Url(keys.authKey)).toHaveLength(32);
		expect(keys.passwordUnlockKey).toHaveLength(32);
		expect(decodeBase64Url(keys.authKey)).not.toEqual(keys.passwordUnlockKey);
	});

	test('a blank email or password or no iterations is refused', async () => {
		await expect(deriveMasterKeys('  ', 'pw', ITERATIONS)).rejects.toThrow('Email cannot be blank');
		await expect(deriveMasterKeys('a@example.com', '', ITERATIONS)).rejects.toThrow('Password cannot be blank');
		await expect(deriveMasterKeys('a@example.com', 'pw', 0)).rejects.toThrow('PBKDF2 iterations must be positive');
	});
});

describe('recovery key', () => {
	test('a new recovery key is 32 random bytes behind its prefix', () => {
		const key = generateRecoveryKey();
		expect(key).toMatch(/^whsp_rec_[A-Za-z0-9_-]{43}$/);
		expect(generateRecoveryKey()).not.toBe(key);
	});

	test('a recovery key with spaces around it derives the same keys', async () => {
		const key = generateRecoveryKey();
		expect(await deriveRecoveryKeys(`  ${key}\n`)).toEqual(await deriveRecoveryKeys(key));
	});

	test('a recovery key with the wrong prefix or length is refused', async () => {
		await expect(deriveRecoveryKeys('whsp_sec_AAAA')).rejects.toThrow('Recovery key must start with whsp_rec_');
		await expect(deriveRecoveryKeys('whsp_rec_AAAA')).rejects.toThrow('Invalid recovery key length: 3');
	});
});

describe('vault', () => {
	test('the vault data key wraps and unwraps under each purpose', async () => {
		const wrapping = generateVaultDataKey();
		const vaultDataKey = generateVaultDataKey();
		for (const purpose of ['password', 'recovery'] as const) {
			const wrapped = await wrapVaultDataKey(wrapping, vaultDataKey, purpose);
			expect(await unwrapVaultDataKey(wrapping, wrapped, purpose)).toEqual(vaultDataKey);
		}
	});

	test('a wrong wrapping key does not unwrap', async () => {
		const wrapped = await wrapVaultDataKey(generateVaultDataKey(), generateVaultDataKey(), 'password');
		await expect(unwrapVaultDataKey(generateVaultDataKey(), wrapped, 'password')).rejects.toThrow('Could not decrypt');
	});

	test('keys of the wrong size are refused', async () => {
		await expect(wrapVaultDataKey(new Uint8Array(16), generateVaultDataKey(), 'password')).rejects.toThrow(
			'AES key must be 32 bytes'
		);
		await expect(wrapVaultDataKey(generateVaultDataKey(), new Uint8Array(31), 'password')).rejects.toThrow(
			'Vault data key must be 32 bytes'
		);
	});

	test('a vault encrypts and decrypts with its data key only', async () => {
		const key = generateVaultDataKey();
		const vault = {
			updated_at_ms: 1_796_472_111_000,
			topics: [{ topic_id: 't', name: 'prod', public_key: 'whsp_pub_x', private_key: 'whsp_sec_x', created_at_ms: 1 }]
		};
		const encrypted = await encryptVault(key, vault);
		const decrypted = await decryptVault(key, encrypted);
		expect(decrypted.topics[0]).toEqual({ ...vault.topics[0], icon: 'terminal', muted: false });
		await expect(decryptVault(generateVaultDataKey(), encrypted)).rejects.toThrow('Could not decrypt');
	});
});

describe('device name', () => {
	test('a sealed name opens to the name for its device', async () => {
		const key = generateVaultDataKey();
		const sealed = await sealDeviceName(key, 'device-1', 'Chrome on macOS');
		expect(await openDeviceName(key, 'device-1', sealed)).toBe('Chrome on macOS');
	});

	test('a sealed name does not open for another device or another key', async () => {
		const key = generateVaultDataKey();
		const sealed = await sealDeviceName(key, 'device-1', 'Firefox on Linux');
		await expect(openDeviceName(key, 'device-2', sealed)).rejects.toThrow('Could not decrypt');
		await expect(openDeviceName(generateVaultDataKey(), 'device-1', sealed)).rejects.toThrow('Could not decrypt');
	});

	test('a name is 1 to 100 utf-16 units sealed to 29 to 328 bytes', async () => {
		const key = generateVaultDataKey();
		expect(decodeBase64Url(await sealDeviceName(key, 'device-1', 'a'))).toHaveLength(29);
		const longest = '工'.repeat(100);
		expect(decodeBase64Url(await sealDeviceName(key, 'device-1', longest))).toHaveLength(328);
		await expect(sealDeviceName(key, 'device-1', '')).rejects.toThrow('A device name is 1 to 100 characters');
		await expect(sealDeviceName(key, 'device-1', 'a'.repeat(101))).rejects.toThrow(
			'A device name is 1 to 100 characters'
		);
	});
});
