import { paraglideVitePlugin } from '@inlang/paraglide-js';
import { sveltekit } from '@sveltejs/kit/vite';
import tailwindcss from '@tailwindcss/vite';
import { playwright } from '@vitest/browser-playwright';
import { searchForWorkspaceRoot } from 'vite';
import { defineConfig } from 'vitest/config';

// The public site's origin, for its canonical URLs, link previews, sitemap.xml and robots.txt (src/lib/site/pages.ts). The site is
// static, so it is baked in at build time: WHSP_SITE_ORIGIN, else the hosted service's. `new URL` rejects a malformed one and
// drops any path.
const siteOrigin = new URL(process.env.WHSP_SITE_ORIGIN ?? 'https://whsp.dev').origin;

export default defineConfig({
	define: { __WHSP_SITE_ORIGIN__: JSON.stringify(siteOrigin) },
	// Compiles messages/*.json into src/lib/paraglide (options in project.inlang/paraglide.config.js).
	plugins: [paraglideVitePlugin({ project: './project.inlang' }), tailwindcss(), sveltekit()],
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
					include: ['src/**/*.test.ts'],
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
