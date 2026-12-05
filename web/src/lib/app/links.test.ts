import { expect, test } from 'vitest';
import { LINK_REL, safeLink } from './links';

test('an http or https url becomes a link', () => {
	expect(safeLink('https://ci.example.com/build/1?x=1#log')).toBe('https://ci.example.com/build/1?x=1#log');
	expect(safeLink('http://192.168.1.20:8123/')).toBe('http://192.168.1.20:8123/');
	expect(safeLink('  HTTPS://Example.com  ')).toBe('https://example.com/');
});

test('anything that is not a whole http or https url stays text', () => {
	for (const text of [
		'javascript:alert(1)',
		'JavaScript:alert(1)',
		'java\nscript:alert(1)',
		'\u0000javascript:alert(1)',
		'data:text/html,<script>alert(1)</script>',
		'vbscript:msgbox(1)',
		'file:///etc/passwd',
		'ftp://example.com/',
		'mailto:ada@example.com',
		'//example.com/x',
		'/app/topics',
		'example.com',
		'https://exa mple.com',
		'https:',
		'not a url',
		'',
		null,
		undefined
	]) {
		expect(safeLink(text), String(text)).toBeNull();
	}
});

test('a link never gives the page it opens a way back', () => {
	expect(LINK_REL.split(' ').sort()).toEqual(['noopener', 'noreferrer']);
});
