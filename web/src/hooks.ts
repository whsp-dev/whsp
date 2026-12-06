import type { Reroute } from '@sveltejs/kit';
import { registerClientLocaleStrategy } from '$lib/i18n';
import { deLocalizeUrl } from '$lib/paraglide/runtime';

registerClientLocaleStrategy();

// Map locale-prefixed site URLs (`/de`, `/de/privacy`) back to SvelteKit's canonical routes (`/`, `/privacy`).
export const reroute: Reroute = ({ url }) => deLocalizeUrl(url).pathname;
