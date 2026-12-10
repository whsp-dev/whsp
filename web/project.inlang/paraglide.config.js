import { readFileSync } from 'node:fs';

const settings = JSON.parse(readFileSync(new URL('./settings.json', import.meta.url), 'utf8'));
const { baseLocale, locales } = settings;
const extraLocales = locales.filter((/** @type {string} */ locale) => locale !== baseLocale);
const siteSubpages = 'docs|docs/cli|docs/self-hosting|docs/security|privacy|terms|delete-account|update';

// The compiler's options, read by both the Vite plugin (dev, build, Vitest) and `npm run i18n` (the types svelte-check needs).
export default {
	outdir: './src/lib/paraglide',
	emitTsDeclarations: true,
	// A file per message rather than Vite's virtual modules: the service worker (src/service-worker/), which SvelteKit builds
	// without this project's Vite plugins, shows notifications in these words too.
	outputStructure: 'message-modules',
	// StaticFiles.kt rejects empty path segments, so `/de/` would 404 while `/de` resolves to `de.html`.
	trailingSlash: 'never',
	// The prerendered site gets its locale from the URL (baseLocale stays unprefixed), remembering an explicit pick for the
	// client-only app; client-only routes keep unprefixed URLs and use the stored pick, then the visitor's browser languages.
	strategy: ['url', 'custom-storage', 'baseLocale'],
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
				...extraLocales.map((/** @type {string} */ locale) => [locale, `:protocol://:domain(.*)::port?/${locale}`]),
				[baseLocale, ':protocol://:domain(.*)::port?/']
			]
		},
		{
			pattern: `:protocol://:domain(.*)::port?/:path(${siteSubpages})`,
			localized: [
				...extraLocales.map((/** @type {string} */ locale) => [
					locale,
					`:protocol://:domain(.*)::port?/${locale}/:path(${siteSubpages})`
				]),
				[baseLocale, `:protocol://:domain(.*)::port?/:path(${siteSubpages})`]
			]
		}
	]
};
