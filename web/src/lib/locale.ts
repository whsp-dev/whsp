import { baseLocale, locales, type Locale } from '$lib/paraglide/runtime';

export interface ParsedLocale {
	tag: string;
	raw: Intl.Locale;
	max: Intl.Locale;
}

export function parseLocale(tag: string): ParsedLocale | null {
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

export function matchesLanguage(candidate: ParsedLocale, target: ParsedLocale): boolean {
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
