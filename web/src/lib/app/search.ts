import type { NotificationPayload } from '$lib/crypto';
import { getLocale } from '$lib/paraglide/runtime';

// Searching messages happens here, in the browser, over what's been opened: the text and the tags are inside the encryption, so the
// server can't (docs/MOBILE.md, decision 10). A query is words, every one of which a message must have: anywhere in its title, body
// or tags, case and accents aside; a word starting with `#` must be one of its tags.

/** The words of [query]; none for a blank one. */
export function searchTerms(query: string): string[] {
	return fold(query)
		.split(/\s+/)
		.filter((term) => term !== '' && term !== '#');
}

/** Whether [payload] has every one of [terms]. */
export function matchesSearch(payload: NotificationPayload, terms: readonly string[]): boolean {
	if (terms.length === 0) return true;
	const tags = payload.tags.map(fold);
	const text = [payload.title ?? '', payload.body, ...tags].map(fold).join('\n');
	return terms.every((term) => (term.startsWith('#') ? tags.includes(term.slice(1)) : text.includes(term)));
}

/** Lower case without accents: `Café` finds `cafe`, and Turkish dotted or dotless `i` matches `i`. */
function fold(text: string): string {
	return text
		.normalize('NFD')
		.replace(/\p{Mn}/gu, '')
		.toLocaleLowerCase(getLocale())
		.replace(/[\u0130\u0131]/gu, 'i');
}
