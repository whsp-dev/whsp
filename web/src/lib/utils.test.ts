import { expect, test } from 'vitest';
import { cn } from './utils';

test('later tailwind utilities win over earlier ones', () => {
	expect(cn('px-2 text-sm', 'px-4')).toBe('text-sm px-4');
});

test('false and empty class values are dropped', () => {
	expect(cn('a', false, undefined, '', { b: true, c: false })).toBe('a b');
});
