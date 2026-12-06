import type { Snippet } from 'svelte';
import { updatePushLocaleIfPresent } from '$lib/app/pushKeys';
import { matchesLanguage, negotiateLocale, parseLocale } from '$lib/locale';
import {
	baseLocale,
	defineCustomClientStrategy,
	getLocale,
	setLocale,
	toLocale,
	type Locale
} from '$lib/paraglide/runtime';

// What the messages in messages/<locale>.json don't cover: which locale formats dates, how browser languages map to
// supported locales, how an explicit choice is persisted, and which document a page shows.

export { negotiateLocale };

export const LOCALE_KEY = 'whsp.locale';

const NATIVE_NAMES: Record<string, string> = {
	'en-GB': 'English',
	de: 'Deutsch',
	fr: 'Français',
	es: 'Español',
	'pt-BR': 'Português (Brasil)',
	it: 'Italiano',
	nl: 'Nederlands',
	pl: 'Polski',
	tr: 'Türkçe',
	ru: 'Русский',
	uk: 'Українська',
	ja: '日本語',
	ko: '한국어',
	'zh-Hans': '简体中文'
};

/** Each supported language's name in that language, never translated. */
export function localeName(locale: Locale): string {
	return NATIVE_NAMES[locale] ?? locale;
}

/** Reads the visitor's explicitly chosen locale from localStorage, or undefined when none is stored. */
export function readStoredLocale(): Locale | undefined {
	try {
		return toLocale(localStorage.getItem(LOCALE_KEY));
	} catch {
		// Storage can be off (a private window, a strict setting): fall back to browser or base locale.
		return undefined;
	}
}

/** Stores the visitor's explicit language pick in localStorage. */
export function writeStoredLocale(locale: Locale): void {
	try {
		localStorage.setItem(LOCALE_KEY, locale);
	} catch {
		// Storage full or refused: the choice still routes on the site or applies until reload.
	}
}

let persistExplicitLocale = false;

/**
 * Remembers the user's explicit language choice (updating `whsp-push` too when notifications are on in this browser)
 * and applies it via Paraglide.
 */
export async function chooseLocale(next: Locale): Promise<void> {
	const current: string = getLocale();
	await updatePushLocaleIfPresent(next).catch(() => undefined);
	persistExplicitLocale = true;
	try {
		await setLocale(next);
	} finally {
		persistExplicitLocale = false;
	}
	if (current === next) writeStoredLocale(next);
}

/** Whether [locale] is the base locale (the language legal documents are written in). */
export function isBaseLocale(locale: string = getLocale()): boolean {
	return locale === baseLocale;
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
 * Registers the stored-choice and browser-language strategies. Outside a browser both yield `undefined` so SSR and
 * prerendering fall back to the URL or `baseLocale`. `custom-storage` only writes `whsp.locale` during an explicit
 * `chooseLocale()` call, never on Paraglide's initial `getLocale()` check.
 */
export function registerClientLocaleStrategy(): void {
	defineCustomClientStrategy('custom-storage', {
		getLocale: () => (typeof window === 'undefined' ? undefined : readStoredLocale()),
		setLocale: (locale) => {
			if (!persistExplicitLocale) return;
			const valid = toLocale(locale);
			if (valid !== undefined) writeStoredLocale(valid);
		}
	});
	defineCustomClientStrategy('custom-navigator', {
		getLocale: () => (typeof window === 'undefined' ? undefined : negotiateLocale(browserLanguages())),
		setLocale: () => undefined
	});
}
