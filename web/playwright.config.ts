import { defineConfig, devices } from '@playwright/test';
import { APP_PORT, APP_URL, SITE_PORT } from './e2e/ports';

// `npm run e2e` builds first. The site's tests run against build/ served like whsp-server serves it (e2e/serve.ts); the app's,
// in e2e/app/, against a real whsp-server serving the same build/ (e2e/whsp-server.ts, which builds the server when it's stale).
export default defineConfig({
	testDir: 'e2e',
	testMatch: '**/*.spec.ts',
	// Links the real CLI once, when it's stale, before any worker starts (e2e/global-setup.ts).
	globalSetup: './e2e/global-setup.ts',
	forbidOnly: process.env.CI !== undefined,
	retries: 0,
	reporter: [['list']],
	outputDir: 'test-results',
	use: { baseURL: `http://localhost:${SITE_PORT}`, trace: 'retain-on-failure' },
	webServer: [
		{
			command: `node e2e/serve.ts ${SITE_PORT}`,
			url: `http://localhost:${SITE_PORT}`,
			reuseExistingServer: false
		},
		{
			command: `node e2e/whsp-server.ts ${APP_PORT}`,
			url: `${APP_URL}/health`,
			reuseExistingServer: false,
			// A cold Kotlin/Native release link takes minutes.
			timeout: 15 * 60_000,
			gracefulShutdown: { signal: 'SIGTERM', timeout: 5000 },
			stdout: 'ignore'
		}
	],
	projects: [
		{ name: 'desktop', use: { ...devices['Desktop Chrome'] } },
		{ name: 'phone', use: { ...devices['Pixel 7'] } },
		{ name: 'safari', use: { ...devices['Desktop Safari'] } }
	]
});
