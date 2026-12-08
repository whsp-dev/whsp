import { m } from '$lib/paraglide/messages';

// Names, not words: a browser's and a system's names read the same in every language. The first match wins, so Edge comes before
// Chrome (whose name it carries too) and an iPhone before macOS (whose "like Mac OS X" it says).
const BROWSERS: [RegExp, string][] = [
	[/Edg(A|iOS)?\//, 'Edge'],
	[/Firefox\/|FxiOS\//, 'Firefox'],
	[/Chrome\/|CriOS\//, 'Chrome'],
	[/Safari\//, 'Safari']
];
const SYSTEMS: [RegExp, string][] = [
	[/iPhone/, 'iOS'],
	[/iPad/, 'iPadOS'],
	[/Android/, 'Android'],
	[/CrOS/, 'ChromeOS'],
	[/Mac OS X|Macintosh/, 'macOS'],
	[/Windows/, 'Windows'],
	[/Linux/, 'Linux']
];

/** What the person would call this browser, "Chrome on macOS", as far as its user agent says; sealed before it's sent. */
export function browserName(userAgent: string): string {
	const browser = BROWSERS.find(([pattern]) => pattern.test(userAgent))?.[1];
	const system = SYSTEMS.find(([pattern]) => pattern.test(userAgent))?.[1];
	if (browser === undefined) return m.account_push_device_name();
	return system === undefined ? browser : m.account_push_device_name_on({ browser, system });
}
