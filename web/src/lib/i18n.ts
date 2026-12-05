import type { Snippet } from 'svelte';
import { baseLocale, getLocale, type Locale } from '$lib/paraglide/runtime';

// What the messages in messages/<locale>.json don't cover: which locale formats dates, and which document a page shows.

/**
 * The locale dates and times are written in: the browser's own variant of the page's language when it has one (an en-US
 * browser reading the en-GB page gets "Dec 5"), else the page's. A date in another language than the words around it is
 * never right.
 */
export function dateLocale(languages: readonly string[] = browserLanguages()): string {
	const page = getLocale();
	return languages.find((tag) => language(tag) === language(page)) ?? page;
}

function browserLanguages(): readonly string[] {
	return typeof navigator === 'undefined' ? [] : navigator.languages;
}

function language(tag: string): string {
	return (tag.split('-')[0] ?? tag).toLowerCase();
}

/** A long text kept whole per locale (a legal page), not as messages: one in the base locale, others as they're translated. */
export type Localized<T> = Record<typeof baseLocale, T> & Partial<Record<Locale, T>>;

/** [versions]' text for the page's locale, else the base locale's. */
export function localized<T>(versions: Localized<T>, locale: Locale = getLocale()): T {
	return versions[locale] ?? versions[baseLocale];
}

/** What `ParaglideMessage` passes a snippet that renders a markup tag of a message (`{#code}…{/code}`): the tag's content. */
export interface Markup {
	children?: Snippet;
}
