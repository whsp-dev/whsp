import { expect, test } from 'vitest';
import { confirmsRecoveryKey, recoveryKeyFile, recoveryKeyFileName } from './recoveryKey';

const KEY = 'whsp_rec_AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAbc-_9Z';

test('the last six characters confirm the key with spaces around them ignored', () => {
	expect(confirmsRecoveryKey(KEY, ' bc-_9Z ')).toBe(true);
	expect(confirmsRecoveryKey(KEY, 'BC-_9Z')).toBe(false);
	expect(confirmsRecoveryKey(KEY, 'c-_9Z')).toBe(false);
});

test('the downloaded file holds the key the account and where to recover', () => {
	const file = recoveryKeyFile('ada@example.com', KEY, 'https://whsp.example.com', 0);
	expect(file).toContain(`\n${KEY}\n`);
	expect(file).toContain('Account: ada@example.com');
	expect(file).toContain('https://whsp.example.com/app/recover');
	expect(file).toContain('1970-01-01T00:00:00.000Z');
});

test('the file name keeps only safe characters of the email', () => {
	expect(recoveryKeyFileName('ada+whsp@example.com')).toBe('whsp-recovery-key-ada_whsp_example.com.txt');
});
