import type { Handle } from '@sveltejs/kit';
import { paraglideMiddleware } from '$lib/paraglide/server';

// The site is prerendered and the app's 200.html is rendered at build time, so this runs only then: it resolves the page's
// locale from its URL and sets `<html lang>`.
export const handle: Handle = ({ event, resolve }) =>
	paraglideMiddleware(event.request, ({ request: localizedRequest, locale }) => {
		event.request = localizedRequest;
		return resolve(event, { transformPageChunk: ({ html }) => html.replace('%lang%', locale) });
	});
