import { expect, test } from 'vitest';
import { loadedCount, loginCommand, messageCount, shellWord } from './compose';

test('a topic name the shell leaves alone is shown as it is', () => {
	for (const name of ['alerts', 'nas-backups', 'ci.main', 'home_assistant', 'a/b']) expect(shellWord(name)).toBe(name);
});

test('any other name is quoted so the command still works when pasted', () => {
	expect(shellWord('nas backups')).toBe("'nas backups'");
	expect(shellWord('$HOME')).toBe("'$HOME'");
	expect(shellWord("bob's box")).toBe(`'bob'\\''s box'`);
	expect(shellWord('')).toBe("''");
});

test('the login line is bare on whsp.dev and names any other server', () => {
	expect(loginCommand('https://whsp.dev')).toBe('whsp login');
	expect(loginCommand('http://192.168.1.20:8080')).toBe('whsp login --server http://192.168.1.20:8080');
	expect(loginCommand('https://relay.example.com')).toBe('whsp login --server https://relay.example.com');
});

test('a message count reads as words', () => {
	expect([0, 1, 2, 200].map(messageCount)).toEqual(['none yet', '1 message', '2 messages', '200 messages']);
});

test('a count with older messages left on the server says only what is loaded', () => {
	expect(loadedCount(3, false)).toBe(messageCount(3));
	expect(loadedCount(0, true)).toBe('none loaded');
	expect(loadedCount(50, true)).toBe('50 loaded');
});
