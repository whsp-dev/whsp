// What a message may link to. A message's `click_url` and action URLs are written by whoever holds the topic's publish key, so they
// are untrusted: only a whole http or https URL becomes a link (opened in a new tab, with `rel="noopener noreferrer"`); anything else
// (`javascript:`, `data:`, a relative path, text that isn't a URL) is shown as text and never followed.

/** [text] as a link target when it is an absolute http or https URL, else null. */
export function safeLink(text: string | null | undefined): string | null {
	if (text === null || text === undefined) return null;
	const trimmed = text.trim();
	// URL() would accept leading or embedded control characters and quietly drop them; a link should be what it says.
	if (trimmed === '' || /[\s\p{Cc}]/u.test(trimmed)) return null;
	let url: URL;
	try {
		url = new URL(trimmed);
	} catch {
		return null;
	}
	if (url.protocol !== 'http:' && url.protocol !== 'https:') return null;
	if (url.hostname === '') return null;
	return url.href;
}

/** What a link's `rel` always is, so the page it opens can't reach back into this one or learn where it came from. */
export const LINK_REL = 'noopener noreferrer';
