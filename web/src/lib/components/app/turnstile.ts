// Cloudflare Turnstile, loaded only when /v1/config gives a site key (a self-hosted server usually doesn't). It is the one script
// the app takes from another origin, and only on the sign-up page.

interface TurnstileOptions {
	sitekey: string;
	theme: 'dark' | 'light';
	/** `flexible` fills its container's width (300 px at least); the default is a fixed 300 px. */
	size?: 'normal' | 'flexible' | 'compact';
	callback: (token: string) => void;
	'expired-callback': () => void;
	'error-callback': () => void;
}

export interface TurnstileApi {
	render(element: HTMLElement, options: TurnstileOptions): string;
	reset(widgetId: string): void;
	remove(widgetId: string): void;
}

declare global {
	interface Window {
		turnstile?: TurnstileApi;
	}
}

const SCRIPT = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
let loading: Promise<TurnstileApi> | undefined;

export function loadTurnstile(): Promise<TurnstileApi> {
	loading ??= new Promise<TurnstileApi>((resolve, reject) => {
		const script = document.createElement('script');
		script.src = SCRIPT;
		script.async = true;
		script.onload = () => {
			if (window.turnstile === undefined) reject(new Error('Turnstile did not load'));
			else resolve(window.turnstile);
		};
		script.onerror = () => {
			loading = undefined;
			reject(new Error('Turnstile could not be reached'));
		};
		document.head.append(script);
	});
	return loading;
}
