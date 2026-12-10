import { readFileSync } from 'node:fs';
import adapter from '@sveltejs/adapter-static';
import { vitePreprocess } from '@sveltejs/vite-plugin-svelte';

const { baseLocale, locales } = JSON.parse(
	readFileSync(new URL('./project.inlang/settings.json', import.meta.url), 'utf8')
);
const siteRoutes = [
	'/',
	'/docs',
	'/docs/cli',
	'/docs/self-hosting',
	'/docs/security',
	'/privacy',
	'/terms',
	'/delete-account',
	'/update'
];
const localizedEntries = locales.flatMap((locale) =>
	locale === baseLocale ? siteRoutes : siteRoutes.map((route) => (route === '/' ? `/${locale}` : `/${locale}${route}`))
);

/** @type {import('@sveltejs/kit').Config} */
const config = {
	preprocess: vitePreprocess(),
	compilerOptions: { runes: true },
	kit: {
		// A static site: `whsp-server` serves it from WHSP_WEB_DIR and answers any page it doesn't have (`/app`, `/app/pair`)
		// with the fallback, which boots the app in the browser.
		adapter: adapter({ fallback: '200.html' }),
		prerender: { entries: ['*', ...localizedEntries] },
		// A tab left open across a deploy hears of it within 15 minutes: its next navigation loads the page afresh, and the inbox
		// offers a reload (design/force-update.md). Never reloaded by itself, which would lose a half-typed form.
		version: { pollInterval: 15 * 60 * 1000 },
		// The service worker only shows web pushes: the app registers it when the person turns notifications on, never on its own.
		serviceWorker: { register: false },
		typescript: {
			// Type-check the browser tests, the build's own plugins (vite/) and their config with the app, so the linter's type-aware
			// rules see them too.
			config: (tsconfig) => {
				tsconfig['include'] = [...tsconfig['include'], '../e2e/**/*.ts', '../playwright.config.ts', '../vite/**/*.ts'];
			}
		}
	}
};

export default config;
