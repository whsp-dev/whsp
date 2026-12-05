import { expect, test } from 'vitest';
import { shellWord } from './compose';

test('a topic name the shell leaves alone is shown as it is', () => {
	for (const name of ['alerts', 'nas-backups', 'ci.main', 'home_assistant', 'a/b']) expect(shellWord(name)).toBe(name);
});

test('any other name is quoted so the command still works when pasted', () => {
	expect(shellWord('nas backups')).toBe("'nas backups'");
	expect(shellWord('$HOME')).toBe("'$HOME'");
	expect(shellWord("bob's box")).toBe(`'bob'\\''s box'`);
	expect(shellWord('')).toBe("''");
});
