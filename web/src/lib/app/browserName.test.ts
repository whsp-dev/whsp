import { expect, test } from 'vitest';
import { browserName } from './browserName';

const MAC_CHROME =
	'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';
const WINDOWS_EDGE =
	'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0';
const LINUX_FIREFOX = 'Mozilla/5.0 (X11; Linux x86_64; rv:133.0) Gecko/20100101 Firefox/133.0';
const IPHONE_SAFARI =
	'Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1';
const ANDROID_CHROME =
	'Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36';

test('a browser is named with its system', () => {
	expect(browserName(MAC_CHROME)).toBe('Chrome on macOS');
	expect(browserName(WINDOWS_EDGE)).toBe('Edge on Windows');
	expect(browserName(LINUX_FIREFOX)).toBe('Firefox on Linux');
	expect(browserName(IPHONE_SAFARI)).toBe('Safari on iOS');
	expect(browserName(ANDROID_CHROME)).toBe('Chrome on Android');
});

test('a browser it does not know is a web browser and one on an unknown system is its name alone', () => {
	expect(browserName('SomethingElse/1.0')).toBe('Web browser');
	expect(browserName('Mozilla/5.0 (Plan 9) Firefox/133.0')).toBe('Firefox');
});
