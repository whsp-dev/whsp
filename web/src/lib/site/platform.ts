// Which Get started tab the landing page opens on. It runs only in the browser (the site is prerendered), and it's a guess the
// visitor can change with one click, so the user-agent string is enough: no client hints, nothing stored.

export type Platform = 'macos' | 'linux' | 'windows' | 'phone';

export const PLATFORMS: readonly Platform[] = ['macos', 'linux', 'windows', 'phone'];

/** What the browser says about itself: `navigator.userAgent` and `navigator.maxTouchPoints`. */
export interface PlatformHints {
	userAgent: string;
	maxTouchPoints: number;
}

/**
 * The visitor's platform. An iPad says it's a Mac, so a Mac with a touch screen is a tablet, and tablets go with phones: neither
 * runs the CLI. Anything unknown is Linux, the server most visitors would send from.
 */
export function detectPlatform({ userAgent, maxTouchPoints }: PlatformHints): Platform {
	if (/Android|iPhone|iPad|iPod/i.test(userAgent)) return 'phone';
	if (/Macintosh|Mac OS X/i.test(userAgent)) return maxTouchPoints > 1 ? 'phone' : 'macos';
	if (/Windows/i.test(userAgent)) return 'windows';
	return 'linux';
}
