import type { Handle } from '@sveltejs/kit';
import { getLocale } from '$lib/paraglide/runtime';

// The site is prerendered and the app's 200.html is rendered at build time, so this runs only then: it names the page's
// language from the locale it was rendered in.
export const handle: Handle = ({ event, resolve }) =>
	resolve(event, { transformPageChunk: ({ html }) => html.replace('%lang%', getLocale()) });
