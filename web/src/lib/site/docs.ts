import type { Component } from 'svelte';
import { m } from '$lib/paraglide/messages';
import { baseLocale, getLocale, type Locale } from '$lib/paraglide/runtime';

// The pages under /docs, in the order their contents column and Previous and Next give them. Each page's words are a whole
// document per locale, src/lib/content/<locale>/docs/<file>.svelte; its title and description are messages, so the contents
// column, the page's head and the links to it are in the page's language whether or not its document is yet.

export interface DocsPage {
	path: '/docs' | '/docs/cli' | '/docs/self-hosting' | '/docs/security';
	file: 'Index' | 'Cli' | 'SelfHosting' | 'Security';
	title: () => string;
	description: () => string;
}

export const DOCS: readonly DocsPage[] = [
	{ path: '/docs', file: 'Index', title: m.docs_index_title, description: m.docs_index_description },
	{ path: '/docs/cli', file: 'Cli', title: m.docs_cli_title, description: m.docs_cli_description },
	{
		path: '/docs/self-hosting',
		file: 'SelfHosting',
		title: m.docs_self_hosting_title,
		description: m.docs_self_hosting_description
	},
	{ path: '/docs/security', file: 'Security', title: m.docs_security_title, description: m.docs_security_description }
];

// Every locale's documents, found by their path: a translation is shown once its file exists.
const DOCUMENTS = import.meta.glob<Component>('../content/*/docs/*.svelte', { eager: true, import: 'default' });

/** [file]'s document in [locale], or the base locale's when it isn't translated yet (`translated` false). */
export function docsDocument(
	file: DocsPage['file'],
	locale: Locale = getLocale()
): { document: Component; translated: boolean } {
	const own = DOCUMENTS[`../content/${locale}/docs/${file}.svelte`];
	if (own !== undefined) return { document: own, translated: true };
	const base = DOCUMENTS[`../content/${baseLocale}/docs/${file}.svelte`];
	if (base === undefined) throw new Error(`no ${baseLocale} document for docs page ${file}`);
	return { document: base, translated: false };
}
