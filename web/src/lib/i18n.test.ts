import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { createParaglide } from '@inlang/paraglide-js';
import { newProject } from '@inlang/sdk';
import { describe, expect, it } from 'vitest';
import { dateLocale, localeName, localized, negotiateLocale, registerClientLocaleStrategy } from './i18n';
import {
	customClientStrategies,
	deLocalizeUrl,
	extractLocaleFromUrl,
	getLocaleForUrl,
	getStrategyForUrl,
	localizeHref
} from './paraglide/runtime';

const WEB = join(import.meta.dirname, '..', '..');
const ALL_LOCALES = [
	'en-GB',
	'de',
	'fr',
	'es',
	'pt-BR',
	'it',
	'nl',
	'pl',
	'tr',
	'ru',
	'uk',
	'ja',
	'ko',
	'zh-Hans'
] as const;

interface ProjectSettings {
	baseLocale: string;
	locales: string[];
}

interface PluralVariant {
	declarations: string[];
	selectors: string[];
	match: Record<string, string>;
}

type MessageEntry = string | PluralVariant[];
type MessageBundle = Record<string, unknown>;

interface TokenScan {
	inputs: Set<string>;
	tags: Set<string>;
	unbalanced: string[];
	invalidBraces: boolean;
}

function readSettings(path: string): ProjectSettings {
	return JSON.parse(readFileSync(path, 'utf8')) as ProjectSettings;
}

function readMessages(path: string): MessageBundle {
	return JSON.parse(readFileSync(path, 'utf8')) as MessageBundle;
}

function isRecord(value: unknown): value is Record<string, unknown> {
	return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function isPluralVariant(value: unknown): value is PluralVariant {
	if (!isRecord(value)) return false;
	return (
		Array.isArray(value.declarations) &&
		value.declarations.every((item) => typeof item === 'string') &&
		Array.isArray(value.selectors) &&
		value.selectors.every((item) => typeof item === 'string') &&
		isRecord(value.match) &&
		Object.values(value.match).every((item) => typeof item === 'string')
	);
}

function isPluralEntry(value: unknown): value is PluralVariant[] {
	return Array.isArray(value) && value.length > 0 && value.every(isPluralVariant);
}

function parseTokens(text: string): TokenScan {
	const inputs = new Set<string>();
	const tags = new Set<string>();
	const stack: string[] = [];
	const unbalanced: string[] = [];
	const tokenPattern = /\{([#/]?[a-zA-Z0-9_]+)\}/g;

	for (const match of text.matchAll(tokenPattern)) {
		const token = match[1];
		if (!token) continue;
		if (token.startsWith('#')) {
			const name = token.slice(1);
			tags.add(name);
			stack.push(name);
		} else if (token.startsWith('/')) {
			const name = token.slice(1);
			const top = stack.pop();
			if (top !== name) unbalanced.push(`unexpected closing tag {/${name}}`);
		} else {
			inputs.add(token);
		}
	}
	for (const open of stack) unbalanced.push(`unclosed tag {#${open}}`);
	const invalidBraces = /[{}]/.test(text.replace(tokenPattern, ''));
	return { inputs, tags, unbalanced, invalidBraces };
}

function setsEqual(a: ReadonlySet<string>, b: ReadonlySet<string>): boolean {
	if (a.size !== b.size) return false;
	for (const item of a) if (!b.has(item)) return false;
	return true;
}

function parsePluralDeclarations(declarations: readonly string[]): {
	declaredInputs: Set<string>;
	selectorInputs: Set<string>;
	exactSelectors: Set<string>;
	pluralSelectors: Set<string>;
} {
	const declaredInputs = new Set<string>();
	const selectorInputs = new Set<string>();
	const exactSelectors = new Set<string>();
	const pluralSelectors = new Set<string>();

	for (const declaration of declarations) {
		const inputMatch = /^input\s+([a-zA-Z0-9_]+)$/.exec(declaration);
		if (inputMatch?.[1]) {
			declaredInputs.add(inputMatch[1]);
			continue;
		}
		const pluralMatch = /^local\s+([a-zA-Z0-9_]+)\s*=\s*([a-zA-Z0-9_]+):\s*plural$/.exec(declaration);
		if (pluralMatch?.[1] && pluralMatch[2]) {
			pluralSelectors.add(pluralMatch[1]);
			selectorInputs.add(pluralMatch[2]);
			continue;
		}
		const exactMatch = /^local\s+([a-zA-Z0-9_]+)\s*=\s*([a-zA-Z0-9_]+)$/.exec(declaration);
		if (exactMatch?.[1] && exactMatch[2]) {
			exactSelectors.add(exactMatch[1]);
			selectorInputs.add(exactMatch[2]);
		}
	}

	return { declaredInputs, selectorInputs, exactSelectors, pluralSelectors };
}

function parseMatchKey(key: string): Map<string, string> {
	const entries = new Map<string, string>();
	for (const part of key.split(',')) {
		const eq = part.indexOf('=');
		if (eq === -1) continue;
		const selector = part.slice(0, eq).trim();
		const value = part.slice(eq + 1).trim();
		if (selector) entries.set(selector, value);
	}
	return entries;
}

function expectedMatchKeys(english: PluralVariant, locale: string): string[] {
	const { exactSelectors, pluralSelectors } = parsePluralDeclarations(english.declarations);
	const categories = new Intl.PluralRules(locale)
		.resolvedOptions()
		.pluralCategories.map((c) => (c === 'other' ? '*' : c));
	const expected = new Set<string>();

	const exactValues = new Map<string, Set<string>>();
	for (const selector of exactSelectors) exactValues.set(selector, new Set());
	for (const key of Object.keys(english.match)) {
		const parsed = parseMatchKey(key);
		for (const selector of exactSelectors) {
			const val = parsed.get(selector);
			if (val && val !== '*') exactValues.get(selector)?.add(val);
		}
	}

	// Exact values (such as countExact=0) short-circuit plural inflection and pair with `*` on other selectors.
	for (const selector of exactSelectors) {
		for (const exactVal of exactValues.get(selector) ?? []) {
			const parts = english.selectors.map((sel) => `${sel}=${sel === selector ? exactVal : '*'}`);
			expected.add(parts.join(', '));
		}
	}

	// For non-exact (`*`) cases, cover the Cartesian product of CLDR plural categories across all plural selectors.
	let combinations: string[][] = [[]];
	for (const selector of english.selectors) {
		const values = pluralSelectors.has(selector) ? categories : ['*'];
		combinations = combinations.flatMap((prefix) => values.map((val) => [...prefix, `${selector}=${val}`]));
	}
	for (const combo of combinations) expected.add(combo.join(', '));

	return [...expected].sort();
}

function validateStringBranch(key: string, englishText: string, translatedText: string, errors: string[]): void {
	const enTokens = parseTokens(englishText);
	const trTokens = parseTokens(translatedText);
	if (trTokens.invalidBraces) errors.push(`${key}: stray or malformed braces`);
	for (const issue of trTokens.unbalanced) errors.push(`${key}: ${issue}`);
	if (!setsEqual(enTokens.inputs, trTokens.inputs)) {
		errors.push(
			`${key}: placeholders mismatch (expected [${[...enTokens.inputs].join(' ')}], got [${[...trTokens.inputs].join(' ')}])`
		);
	}
	if (!setsEqual(enTokens.tags, trTokens.tags)) {
		errors.push(
			`${key}: markup tags mismatch (expected [${[...enTokens.tags].join(' ')}], got [${[...trTokens.tags].join(' ')}])`
		);
	}
}

function validatePluralEntry(
	key: string,
	englishVariants: readonly PluralVariant[],
	translatedValue: unknown,
	locale: string,
	errors: string[]
): void {
	if (!isPluralEntry(translatedValue) || translatedValue.length !== englishVariants.length) {
		errors.push(`${key}: expected plural variant array of length ${englishVariants.length}`);
		return;
	}

	for (let i = 0; i < englishVariants.length; i++) {
		const en = englishVariants[i];
		const tr = translatedValue[i];
		if (!en || !tr) continue;

		if (JSON.stringify(tr.declarations) !== JSON.stringify(en.declarations)) {
			errors.push(`${key}: declarations differ from english`);
		}
		if (JSON.stringify(tr.selectors) !== JSON.stringify(en.selectors)) {
			errors.push(`${key}: selectors differ from english`);
		}

		const expectedKeys = expectedMatchKeys(en, locale);
		const actualKeys = Object.keys(tr.match).sort();
		if (JSON.stringify(actualKeys) !== JSON.stringify(expectedKeys)) {
			errors.push(`${key}: match keys [${actualKeys.join('; ')}] do not cover expected [${expectedKeys.join('; ')}]`);
		}

		const { declaredInputs, selectorInputs } = parsePluralDeclarations(en.declarations);
		const allowedInputs = new Set(declaredInputs);
		const englishUsedInputs = new Set<string>();
		const requiredTags = new Set<string>();

		for (const branch of Object.values(en.match)) {
			const scan = parseTokens(branch);
			for (const input of scan.inputs) {
				allowedInputs.add(input);
				englishUsedInputs.add(input);
			}
			for (const tag of scan.tags) requiredTags.add(tag);
		}

		const requiredInputs = new Set<string>();
		for (const input of englishUsedInputs) {
			if (!selectorInputs.has(input)) requiredInputs.add(input);
		}

		for (const [branchKey, branchText] of Object.entries(tr.match)) {
			const scan = parseTokens(branchText);
			if (scan.invalidBraces) errors.push(`${key}[${branchKey}]: stray or malformed braces`);
			for (const issue of scan.unbalanced) errors.push(`${key}[${branchKey}]: ${issue}`);
			for (const input of scan.inputs) {
				if (!allowedInputs.has(input)) errors.push(`${key}[${branchKey}]: unknown placeholder {${input}}`);
			}
			for (const required of requiredInputs) {
				if (!scan.inputs.has(required)) errors.push(`${key}[${branchKey}]: missing placeholder {${required}}`);
			}
			if (!setsEqual(scan.tags, requiredTags)) {
				errors.push(
					`${key}[${branchKey}]: markup tags mismatch (expected [${[...requiredTags].join(' ')}], got [${[...scan.tags].join(' ')}])`
				);
			}
		}
	}
}

function findLocaleParityErrors(english: MessageBundle, translated: MessageBundle, locale: string): string[] {
	const errors: string[] = [];
	const englishKeys = Object.keys(english).filter((key) => key !== '$schema');
	const translatedKeys = Object.keys(translated).filter((key) => key !== '$schema');
	const englishSet = new Set(englishKeys);
	const translatedSet = new Set(translatedKeys);

	for (const key of englishKeys) {
		if (!translatedSet.has(key)) errors.push(`${key}: missing translation`);
	}
	for (const key of translatedKeys) {
		if (!englishSet.has(key)) errors.push(`${key}: extra key not in english`);
	}

	for (const key of englishKeys) {
		if (!translatedSet.has(key)) continue;
		const enValue = english[key] as MessageEntry;
		const trValue = translated[key];
		if (typeof enValue === 'string') {
			if (typeof trValue !== 'string') {
				errors.push(`${key}: expected string message`);
				continue;
			}
			validateStringBranch(key, enValue, trValue, errors);
		} else if (isPluralEntry(enValue)) {
			validatePluralEntry(key, enValue, trValue, locale, errors);
		}
	}

	return errors;
}

describe('date locale', () => {
	it('takes the browser variant of the page language', () => {
		expect(dateLocale(['de-DE', 'en-US', 'en-GB'])).toBe('en-US');
	});

	it('takes the page locale when the browser has no variant of its language', () => {
		expect(dateLocale(['de-DE', 'fr'])).toBe('en-GB');
		expect(dateLocale(['fr-FR'])).toBe('en-GB');
	});

	it('returns american dates for an american browser reading british english', () => {
		expect(dateLocale(['en-US'])).toBe('en-US');
	});

	it('matches languages whatever their case', () => {
		expect(dateLocale(['EN-au'])).toBe('EN-au');
	});

	it('keeps traditional chinese browsers off simplified chinese dates and vice versa', () => {
		expect(dateLocale(['zh-TW'])).toBe('en-GB');
		expect(dateLocale(['zh-TW'], 'zh-Hans')).toBe('zh-Hans');
		expect(dateLocale(['zh-CN'], 'zh-Hans')).toBe('zh-CN');
		expect(dateLocale(['zh-SG'], 'zh-Hans')).toBe('zh-SG');
	});

	it('skips empty and malformed tags safely', () => {
		expect(dateLocale(['', 'not_a_locale', 'en-US'])).toBe('en-US');
	});
});

describe('negotiate locale', () => {
	it('matches regional variants to their base language', () => {
		expect(negotiateLocale(['de-AT'], ALL_LOCALES)).toBe('de');
		expect(negotiateLocale(['pt-PT'], ALL_LOCALES)).toBe('pt-BR');
		expect(negotiateLocale(['en-US'], ALL_LOCALES)).toBe('en-GB');
	});

	it('matches case-insensitive exact tags', () => {
		expect(negotiateLocale(['pt-br'], ALL_LOCALES)).toBe('pt-BR');
		expect(negotiateLocale(['zh-hans'], ALL_LOCALES)).toBe('zh-Hans');
	});

	it('matches simplified chinese tags to zh-Hans', () => {
		expect(negotiateLocale(['zh-CN'], ALL_LOCALES)).toBe('zh-Hans');
		expect(negotiateLocale(['zh-SG'], ALL_LOCALES)).toBe('zh-Hans');
		expect(negotiateLocale(['zh-Hans-CN'], ALL_LOCALES)).toBe('zh-Hans');
	});

	it('does not match traditional chinese tags to zh-Hans', () => {
		expect(negotiateLocale(['zh-TW'], ALL_LOCALES)).toBe('en-GB');
		expect(negotiateLocale(['zh-HK'], ALL_LOCALES)).toBe('en-GB');
		expect(negotiateLocale(['zh-MO'], ALL_LOCALES)).toBe('en-GB');
		expect(negotiateLocale(['zh-Hant'], ALL_LOCALES)).toBe('en-GB');
		expect(negotiateLocale(['zh-Hant-TW'], ALL_LOCALES)).toBe('en-GB');
	});

	it('falls through to later preferred languages when earlier ones do not match', () => {
		expect(negotiateLocale(['sv-SE', 'de-AT'], ALL_LOCALES)).toBe('de');
		expect(negotiateLocale(['zh-TW', 'ja'], ALL_LOCALES)).toBe('ja');
	});

	it('falls back when nothing matches or tags are invalid', () => {
		expect(negotiateLocale(['xx-YY'], ALL_LOCALES)).toBe('en-GB');
		expect(negotiateLocale(['', 'bad_tag', '12345'], ALL_LOCALES)).toBe('en-GB');
		expect(negotiateLocale(['en-US'])).toBe('en-GB');
		expect(negotiateLocale(['xx-YY'])).toBe('en-GB');
	});
});

describe('localized', () => {
	it('picks the version for the page locale', () => {
		expect(localized({ 'en-GB': 'policy' })).toBe('policy');
	});
});

describe('message parity', () => {
	const settings = readSettings(join(WEB, 'project.inlang', 'settings.json'));
	const english = readMessages(join(WEB, 'messages', `${settings.baseLocale}.json`));

	it('english base messages have valid placeholders markup and plurals', () => {
		const issues: string[] = [];
		for (const [key, value] of Object.entries(english)) {
			if (key === '$schema') continue;
			if (typeof value === 'string') {
				const scan = parseTokens(value);
				if (scan.invalidBraces) issues.push(`${key}: stray or malformed braces`);
				for (const issue of scan.unbalanced) issues.push(`${key}: ${issue}`);
			} else if (isPluralEntry(value)) {
				for (const variant of value) {
					for (const [branchKey, branchText] of Object.entries(variant.match)) {
						const scan = parseTokens(branchText);
						if (scan.invalidBraces) issues.push(`${key}[${branchKey}]: stray or malformed braces`);
						for (const issue of scan.unbalanced) issues.push(`${key}[${branchKey}]: ${issue}`);
					}
				}
			} else {
				issues.push(`${key}: unexpected entry shape`);
			}
		}
		expect(issues).toEqual([]);
	});

	it('all configured locales have the same keys placeholders markup and plural forms as english', () => {
		const errors: string[] = [];
		for (const locale of settings.locales) {
			if (locale === settings.baseLocale) continue;
			const translated = readMessages(join(WEB, 'messages', `${locale}.json`));
			for (const issue of findLocaleParityErrors(english, translated, locale)) {
				errors.push(`${locale}: ${issue}`);
			}
		}
		expect(errors).toEqual([]);
	});

	it('detects missing keys placeholders markup mismatches and missing plural categories', () => {
		const sampleEnglish: MessageBundle = {
			$schema: 'https://inlang.com/schema/inlang-message-format',
			greeting: 'Hello {#code}{name}{/code}',
			push_new_messages: [
				{
					declarations: ['input count', 'local countPlural = count: plural'],
					selectors: ['countPlural'],
					match: {
						'countPlural=one': 'A new message arrived.',
						'countPlural=*': '{count} new messages arrived.'
					}
				}
			],
			site_demo_announcement: [
				{
					declarations: ['input count', 'input body', 'local countPlural = count: plural'],
					selectors: ['countPlural'],
					match: {
						'countPlural=one': 'Sent {count} byte: {body}',
						'countPlural=*': 'Sent {count} bytes: {body}'
					}
				}
			],
			cli_topic_count: [
				{
					declarations: ['input count', 'local countExact = count', 'local countPlural = count: plural'],
					selectors: ['countExact', 'countPlural'],
					match: {
						'countExact=0, countPlural=*': 'none yet',
						'countExact=*, countPlural=one': '{count} message',
						'countExact=*, countPlural=*': '{count} messages'
					}
				}
			]
		};

		const validJapanese: MessageBundle = {
			greeting: 'こんにちは {#code}{name}{/code}',
			push_new_messages: [
				{
					declarations: ['input count', 'local countPlural = count: plural'],
					selectors: ['countPlural'],
					match: {
						'countPlural=*': '{count} 件の新しいメッセージが届きました。'
					}
				}
			],
			site_demo_announcement: [
				{
					declarations: ['input count', 'input body', 'local countPlural = count: plural'],
					selectors: ['countPlural'],
					match: {
						'countPlural=*': '{count} バイト送信: {body}'
					}
				}
			],
			cli_topic_count: [
				{
					declarations: ['input count', 'local countExact = count', 'local countPlural = count: plural'],
					selectors: ['countExact', 'countPlural'],
					match: {
						'countExact=0, countPlural=*': 'まだありません',
						'countExact=*, countPlural=*': '{count} 件'
					}
				}
			]
		};
		expect(findLocaleParityErrors(sampleEnglish, validJapanese, 'ja')).toEqual([]);

		const validGermanOmittingOneCount: MessageBundle = {
			greeting: 'Hallo {#code}{name}{/code}',
			push_new_messages: [
				{
					declarations: ['input count', 'local countPlural = count: plural'],
					selectors: ['countPlural'],
					match: {
						'countPlural=one': 'Eine neue Nachricht ist eingetroffen.',
						'countPlural=*': '{count} neue Nachrichten sind eingetroffen.'
					}
				}
			],
			site_demo_announcement: [
				{
					declarations: ['input count', 'input body', 'local countPlural = count: plural'],
					selectors: ['countPlural'],
					match: {
						'countPlural=one': '{count} Byte gesendet: {body}',
						'countPlural=*': '{count} Bytes gesendet: {body}'
					}
				}
			],
			cli_topic_count: [
				{
					declarations: ['input count', 'local countExact = count', 'local countPlural = count: plural'],
					selectors: ['countExact', 'countPlural'],
					match: {
						'countExact=0, countPlural=*': 'noch keine',
						'countExact=*, countPlural=one': '{count} Nachricht',
						'countExact=*, countPlural=*': '{count} Nachrichten'
					}
				}
			]
		};
		expect(findLocaleParityErrors(sampleEnglish, validGermanOmittingOneCount, 'de')).toEqual([]);

		const brokenPolish: MessageBundle = {
			greeting: 'Cześć {wrong}',
			extra_key: 'extra',
			push_new_messages: [
				{
					declarations: ['input count', 'local countPlural = count: plural'],
					selectors: ['countPlural'],
					match: {
						'countPlural=one': 'Nowa wiadomość od {unknown}.',
						'countPlural=*': '{count} nowych wiadomości.'
					}
				}
			],
			site_demo_announcement: [
				{
					declarations: ['input count', 'input body', 'local countPlural = count: plural'],
					selectors: ['countPlural'],
					match: {
						'countPlural=one': 'Wysłano {count} bajt',
						'countPlural=few': 'Wysłano {count} bajty: {body}',
						'countPlural=many': 'Wysłano {count} bajtów: {body}',
						'countPlural=*': 'Wysłano {count} bajtów: {body}'
					}
				}
			]
		};
		const brokenErrors = findLocaleParityErrors(sampleEnglish, brokenPolish, 'pl');
		expect(brokenErrors.some((error) => error.includes('cli_topic_count: missing translation'))).toBe(true);
		expect(brokenErrors.some((error) => error.includes('extra_key: extra key'))).toBe(true);
		expect(brokenErrors.some((error) => error.includes('greeting: placeholders mismatch'))).toBe(true);
		expect(brokenErrors.some((error) => error.includes('greeting: markup tags mismatch'))).toBe(true);
		expect(brokenErrors.some((error) => error.includes('push_new_messages: match keys'))).toBe(true);
		expect(brokenErrors.some((error) => error.includes('unknown placeholder {unknown}'))).toBe(true);
		expect(brokenErrors.some((error) => error.includes('missing placeholder {body}'))).toBe(true);
	});
});

describe('locale name', () => {
	it('returns native language names for supported locales', () => {
		expect(localeName('en-GB')).toBe('English');
		expect(localeName('de')).toBe('Deutsch');
		expect(localeName('fr')).toBe('Français');
		expect(localeName('es')).toBe('Español');
		expect(localeName('pt-BR')).toBe('Português (Brasil)');
		expect(localeName('it')).toBe('Italiano');
		expect(localeName('nl')).toBe('Nederlands');
		expect(localeName('pl')).toBe('Polski');
		expect(localeName('tr')).toBe('Türkçe');
		expect(localeName('ru')).toBe('Русский');
		expect(localeName('uk')).toBe('Українська');
		expect(localeName('ja')).toBe('日本語');
		expect(localeName('ko')).toBe('한국어');
		expect(localeName('zh-Hans')).toBe('简体中文');
	});
});

describe('site url routing', () => {
	it('localizes and delocalizes site routes across locales while leaving app and human check unprefixed', async () => {
		const locales = ['en-GB', 'de', 'pt-BR', 'zh-Hans'];
		const baseLocale = 'en-GB';
		const extraLocales = locales.filter((locale) => locale !== baseLocale);
		const siteSubpages = 'privacy|terms|delete-account|update';

		const runtime = await createParaglide({
			blob: await newProject({ settings: { baseLocale, locales } }),
			strategy: ['url', 'custom-storage', 'baseLocale'],
			trailingSlash: 'never',
			routeStrategies: [
				{
					match: ':protocol://:domain(.*)::port?/app/:path(.*)?',
					strategy: ['custom-storage', 'custom-navigator', 'baseLocale']
				},
				{
					match: ':protocol://:domain(.*)::port?/human-check',
					strategy: ['custom-storage', 'custom-navigator', 'baseLocale']
				}
			],
			urlPatterns: [
				{
					pattern: ':protocol://:domain(.*)::port?/',
					localized: [
						...extraLocales.map((locale): [string, string] => [locale, `:protocol://:domain(.*)::port?/${locale}`]),
						[baseLocale, ':protocol://:domain(.*)::port?/']
					]
				},
				{
					pattern: `:protocol://:domain(.*)::port?/:path(${siteSubpages})`,
					localized: [
						...extraLocales.map((locale): [string, string] => [
							locale,
							`:protocol://:domain(.*)::port?/${locale}/:path(${siteSubpages})`
						]),
						[baseLocale, `:protocol://:domain(.*)::port?/:path(${siteSubpages})`]
					]
				}
			]
		});
		runtime.overwriteGetUrlOrigin(() => 'https://example.com');
		runtime.overwriteGetLocale(() => 'en-GB');

		expect(runtime.localizeHref('/', { locale: 'en-GB' })).toBe('/');
		expect(runtime.localizeHref('/', { locale: 'de' })).toBe('/de');
		expect(runtime.localizeHref('/', { locale: 'pt-BR' })).toBe('/pt-BR');
		expect(runtime.localizeHref('/privacy', { locale: 'en-GB' })).toBe('/privacy');
		expect(runtime.localizeHref('/privacy', { locale: 'de' })).toBe('/de/privacy');
		expect(runtime.localizeHref('/terms', { locale: 'zh-Hans' })).toBe('/zh-Hans/terms');
		expect(runtime.localizeHref('/delete-account', { locale: 'de' })).toBe('/de/delete-account');
		expect(runtime.localizeHref('/app', { locale: 'de' })).toBe('/app');
		expect(runtime.localizeHref('/app/topics', { locale: 'de' })).toBe('/app/topics');
		expect(runtime.localizeHref('/human-check', { locale: 'de' })).toBe('/human-check');

		expect(runtime.deLocalizeUrl('https://example.com/').pathname).toBe('/');
		expect(runtime.deLocalizeUrl('https://example.com/de').pathname).toBe('/');
		expect(runtime.deLocalizeUrl('https://example.com/de/').pathname).toBe('/');
		expect(runtime.deLocalizeUrl('https://example.com/de/privacy').pathname).toBe('/privacy');
		expect(runtime.deLocalizeUrl('https://example.com/pt-BR/delete-account').pathname).toBe('/delete-account');
		expect(runtime.extractLocaleFromUrl('https://example.com/')).toBe('en-GB');
		expect(runtime.extractLocaleFromUrl('https://example.com/de')).toBe('de');
		expect(runtime.extractLocaleFromUrl('https://example.com/de/privacy')).toBe('de');
		expect(runtime.extractLocaleFromUrl('https://example.com/app')).toBeUndefined();
		expect(runtime.extractLocaleFromUrl('https://example.com/human-check')).toBeUndefined();

		expect(runtime.getStrategyForUrl('https://example.com/')).toEqual(['url', 'custom-storage', 'baseLocale']);
		expect(runtime.getStrategyForUrl('https://example.com/de/privacy')).toEqual([
			'url',
			'custom-storage',
			'baseLocale'
		]);
		expect(runtime.getStrategyForUrl('https://example.com/app')).toEqual([
			'custom-storage',
			'custom-navigator',
			'baseLocale'
		]);
		expect(runtime.getStrategyForUrl('https://example.com/app/topics')).toEqual([
			'custom-storage',
			'custom-navigator',
			'baseLocale'
		]);
		expect(runtime.getStrategyForUrl('https://example.com/human-check')).toEqual([
			'custom-storage',
			'custom-navigator',
			'baseLocale'
		]);
	});

	it('wires the compiled runtime and client locale strategies', () => {
		registerClientLocaleStrategy();
		expect(customClientStrategies.has('custom-storage')).toBe(true);
		expect(customClientStrategies.has('custom-navigator')).toBe(true);
		expect(getStrategyForUrl('https://example.com/')).toEqual(['url', 'custom-storage', 'baseLocale']);
		expect(getStrategyForUrl('https://example.com/app')).toEqual(['custom-storage', 'custom-navigator', 'baseLocale']);
		expect(getStrategyForUrl('https://example.com/app/topics')).toEqual([
			'custom-storage',
			'custom-navigator',
			'baseLocale'
		]);
		expect(getStrategyForUrl('https://example.com/human-check')).toEqual([
			'custom-storage',
			'custom-navigator',
			'baseLocale'
		]);
		expect(getLocaleForUrl('https://example.com/app')).toBe('en-GB');
		expect(extractLocaleFromUrl('https://example.com/de/privacy')).toBe('de');
		expect(localizeHref('/privacy', { locale: 'en-GB' })).toBe('/privacy');
		expect(localizeHref('/privacy', { locale: 'de' })).toBe('/de/privacy');
		expect(deLocalizeUrl('https://example.com/privacy').pathname).toBe('/privacy');
		expect(deLocalizeUrl('https://example.com/de/privacy').pathname).toBe('/privacy');
	});
});
