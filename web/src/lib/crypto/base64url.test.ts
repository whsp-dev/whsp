import { describe, expect, test } from 'vitest';
import { decodeBase64Url, encodeBase64Url } from './base64url';
import { utf8 } from './bytes';

describe('base64url', () => {
	test('it encodes without padding in the url safe alphabet', () => {
		expect(encodeBase64Url(new Uint8Array([]))).toBe('');
		expect(encodeBase64Url(utf8('f'))).toBe('Zg');
		expect(encodeBase64Url(utf8('fo'))).toBe('Zm8');
		expect(encodeBase64Url(utf8('foo'))).toBe('Zm9v');
		expect(encodeBase64Url(new Uint8Array([0xfb, 0xff, 0xbf]))).toBe('-_-_');
	});

	test('every length round trips', () => {
		const bytes = crypto.getRandomValues(new Uint8Array(100));
		for (let length = 0; length <= bytes.length; length++) {
			const part = bytes.slice(0, length);
			expect(decodeBase64Url(encodeBase64Url(part))).toEqual(part);
		}
	});

	test('it refuses padding and the standard alphabet', () => {
		expect(() => decodeBase64Url('Zg==')).toThrow('Invalid Base64URL character');
		expect(() => decodeBase64Url('+/+/')).toThrow('Invalid Base64URL character');
		expect(() => decodeBase64Url('Zm 9')).toThrow('Invalid Base64URL character');
	});

	test('it refuses a length no bytes encode to', () => {
		expect(() => decodeBase64Url('Zm9vY')).toThrow('Invalid Base64URL length');
	});

	test('it refuses a second spelling of the same bytes', () => {
		expect(decodeBase64Url('Zg')).toEqual(utf8('f'));
		expect(() => decodeBase64Url('Zh')).toThrow('the pad bits must be zero');
	});
});
