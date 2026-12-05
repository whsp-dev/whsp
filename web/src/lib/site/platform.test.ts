import { describe, expect, it } from 'vitest';
import { detectPlatform } from './platform';

const MAC =
	'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15';
const WINDOWS =
	'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36';
const LINUX = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36';
const ANDROID =
	'Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36';
const IPHONE =
	'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1';

describe('detectPlatform', () => {
	it('finds a mac', () => {
		expect(detectPlatform({ userAgent: MAC, maxTouchPoints: 0 })).toBe('macos');
	});

	it('takes an ipad that says it is a mac for a phone', () => {
		expect(detectPlatform({ userAgent: MAC, maxTouchPoints: 5 })).toBe('phone');
	});

	it('finds windows', () => {
		expect(detectPlatform({ userAgent: WINDOWS, maxTouchPoints: 0 })).toBe('windows');
	});

	it('finds linux', () => {
		expect(detectPlatform({ userAgent: LINUX, maxTouchPoints: 0 })).toBe('linux');
	});

	it('takes android for a phone and not linux', () => {
		expect(detectPlatform({ userAgent: ANDROID, maxTouchPoints: 5 })).toBe('phone');
	});

	it('takes an iphone for a phone and not a mac', () => {
		expect(detectPlatform({ userAgent: IPHONE, maxTouchPoints: 5 })).toBe('phone');
	});

	it('falls back to linux for a browser it does not know', () => {
		expect(detectPlatform({ userAgent: '', maxTouchPoints: 0 })).toBe('linux');
	});
});
