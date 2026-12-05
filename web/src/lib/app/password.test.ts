import { expect, test } from 'vitest';
import { PASSWORD_MIN, passwordStrength } from './password';

test('anything under the minimum is too short and nothing else is required', () => {
	expect(passwordStrength('a'.repeat(PASSWORD_MIN - 1)).level).toBe('too-short');
	expect(passwordStrength('plainlowercasewords').level).not.toBe('too-short');
});

test('a long passphrase of plain words is strong without digits or symbols', () => {
	expect(passwordStrength('correct horse battery staple').level).toBe('strong');
});

test('a strong password gets no advice beside its level', () => {
	expect(passwordStrength('correct horse battery staple').hint).toBeNull();
});

test('a common password with a little added is weak', () => {
	expect(passwordStrength('Password123').level).toBe('weak');
});

test('repeats and keyboard runs count for little', () => {
	expect(passwordStrength('aaaaaaaaaaaa').level).toBe('weak');
	expect(passwordStrength('qwertyuiop12345').level).toBe('weak');
});

test('the email in the password makes it weak', () => {
	expect(passwordStrength('adalovelace-1815-engine', 'adalovelace@example.com')).toMatchObject({ level: 'weak' });
});

test('characters outside ascii count by code point', () => {
	expect(passwordStrength('éèêëēėę').level).toBe('too-short');
	expect(passwordStrength('日本語のパスワードです').score).toBeGreaterThanOrEqual(3);
});
