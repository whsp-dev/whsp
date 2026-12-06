import { readFileSync } from 'node:fs';
import { paraglideVitePlugin } from '@inlang/paraglide-js';
import { sveltekit } from '@sveltejs/kit/vite';
import tailwindcss from '@tailwindcss/vite';
import { playwright } from '@vitest/browser-playwright';
import { searchForWorkspaceRoot } from 'vite';
import { defineConfig } from 'vitest/config';
import { packageNotice, thirdPartyLicences } from './vite/thirdPartyLicences';

// The public site's origin, for its canonical URLs, link previews, sitemap.xml and robots.txt (src/lib/site/pages.ts). The site is
// static, so it is baked in at build time: WHSP_SITE_ORIGIN, else the hosted service's. `new URL` rejects a malformed one and
// drops any path.
const siteOrigin = new URL(process.env.WHSP_SITE_ORIGIN ?? 'https://whsp.dev').origin;

// whsp's version, the one release the site's install steps download: whsp.version in the repository's gradle.properties, which the
// Android app and the CLI read too.
const version = /^whsp\.version=(\d+\.\d+\.\d+)$/m.exec(readFileSync('../gradle.properties', 'utf8'))?.[1];
if (version === undefined) throw new Error('no whsp.version in ../gradle.properties');

export default defineConfig({
	define: { __WHSP_SITE_ORIGIN__: JSON.stringify(siteOrigin), __WHSP_VERSION__: JSON.stringify(version) },
	// Compiles messages/*.json into src/lib/paraglide (options in project.inlang/paraglide.config.js).
	plugins: [
		paraglideVitePlugin({ project: './project.inlang' }),
		tailwindcss(),
		sveltekit(),
		// build/third-party-licences.txt: the licences of everything third-party the site and the app ship (vite/thirdPartyLicences.ts).
		// Besides the bundle's npm packages: shadcn-svelte's components, copied into src/lib/components/ui, and Paraglide's runtime,
		// generated into src/lib/paraglide.
		thirdPartyLicences({
			stylesheet: 'src/app.css',
			nodeModules: 'node_modules',
			extra: (moduleIds) => [
				{
					name: 'shadcn-svelte',
					version: '',
					licence: 'MIT',
					note: 'components copied into the app',
					text: readFileSync('licences/shadcn-svelte.txt', 'utf8')
				},
				...(moduleIds.some((id) => id.includes('/src/lib/paraglide/'))
					? [packageNotice('node_modules/@inlang/paraglide-js', 'its runtime, generated into the app')]
					: [])
			]
		})
	],
	server: {
		// `npm run dev` talks to a local whsp-server (README.md, "Web App"); WHSP_DEV_API points elsewhere.
		proxy: { '/v1': { target: process.env.WHSP_DEV_API ?? 'http://127.0.0.1:8080', ws: true } },
		// The crypto tests read protocol/test-vectors.json from the repo root, which the browser tests fetch through Vite.
		fs: { allow: [searchForWorkspaceRoot(process.cwd()), '../protocol'] }
	},
	test: {
		projects: [
			{
				extends: true,
				test: {
					name: 'unit',
					environment: 'node',
					include: ['src/**/*.test.ts', 'vite/**/*.test.ts'],
					exclude: ['src/**/*.browser.test.ts']
				}
			},
			{
				// The crypto again in real browsers: Node's WebCrypto is not the one people run it in. And what only a browser has, such
				// as IndexedDB (`*.browser.test.ts`).
				extends: true,
				test: {
					name: 'browser',
					include: ['src/lib/crypto/**/*.test.ts', 'src/**/*.browser.test.ts'],
					browser: {
						enabled: true,
						provider: playwright(),
						headless: true,
						screenshotFailures: false,
						instances: [{ browser: 'chromium' }, { browser: 'webkit' }]
					}
				}
			}
		]
	}
});
