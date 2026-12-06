import type { Snippet } from 'svelte';
import { baseLocale, defineCustomClientStrategy, getLocale, locales, type Locale } from '$lib/paraglide/runtime';

// What the messages in messages/<locale>.json don't cover: which locale formats dates, how browser languages map to
// supported locales, and which document a page shows.

interface ParsedLocale {
	tag: string;
	raw: Intl.Locale;
	max: Intl.Locale;
}

function parseLocale(tag: string): ParsedLocale | null {
	const trimmed = tag.trim();
	if (!trimmed) return null;
	try {
		const raw = new Intl.Locale(trimmed);
		if (raw.language === 'und') return null;
		return { tag: trimmed, raw, max: raw.maximize() };
	} catch {
		return null;
	}
}

function matchesLanguage(candidate: ParsedLocale, target: ParsedLocale): boolean {
	if (candidate.max.language !== target.max.language) return false;
	const scriptSensitive =
		candidate.raw.script !== undefined || target.raw.script !== undefined || candidate.max.language === 'zh';
	return !scriptSensitive || candidate.max.script === target.max.script;
}

/**
 * Picks the best matching locale from [available] for a prioritised list of BCP 47 tags [requested], falling back to
 * [fallback] when nothing matches. Compares maximized scripts when a candidate or requested tag specifies one, or for
 * Chinese (`zh`), so `zh-CN`/`zh-SG` match `zh-Hans` while `zh-TW`/`zh-HK` fall through instead of getting Simplified.
 */
export function negotiateLocale(requested: readonly string[]): Locale;
export function negotiateLocale<T extends string, F extends string = Locale>(
	requested: readonly string[],
	available: readonly T[],
	fallback?: F
): T | F;
export function negotiateLocale(
	requested: readonly string[],
	available: readonly string[] = locales,
	fallback: string = baseLocale
): string {
	const candidates: { original: string; parsed: ParsedLocale }[] = [];
	for (const tag of available) {
		const parsed = parseLocale(tag);
		if (parsed) candidates.push({ original: tag, parsed });
	}

	for (const rawTag of requested) {
		const parsed = parseLocale(rawTag);
		if (!parsed) continue;
		const lower = parsed.tag.toLowerCase();
		const exact = candidates.find((candidate) => candidate.original.toLowerCase() === lower);
		if (exact) return exact.original;
		const match = candidates.find((candidate) => matchesLanguage(candidate.parsed, parsed));
		if (match) return match.original;
	}
	return fallback;
}

/**
 * The locale dates and times are written in: the browser's own variant of the page's language when it has one (an en-US
 * browser reading the en-GB page gets "Dec 5"), else the page's. A date in another language (or another Chinese script)
 * than the words around it is never right.
 */
export function dateLocale(languages: readonly string[] = browserLanguages(), page: string = getLocale()): string {
	const target = parseLocale(page);
	if (!target) return page;
	return (
		languages.find((tag) => {
			const parsed = parseLocale(tag);
			return parsed !== null && matchesLanguage(target, parsed);
		}) ?? page
	);
}

function browserLanguages(): readonly string[] {
	return typeof navigator === 'undefined' ? [] : navigator.languages;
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

/**
 * Registers the browser-language strategy used by client-only routes (`/app`, `/human-check`), whose URLs carry no locale.
 * Outside a browser it yields `undefined` so SSR and prerendering fall back to `baseLocale`.
 */
export function registerClientLocaleStrategy(): void {
	defineCustomClientStrategy('custom-navigator', {
		getLocale: () => (typeof window === 'undefined' ? undefined : negotiateLocale(browserLanguages())),
		setLocale: () => undefined
	});
}
