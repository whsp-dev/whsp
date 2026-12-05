import { defineConfig, devices } from '@playwright/test';

// `npm run e2e` builds first; the tests run against build/ served like whsp-server serves it. E2E_PORT gives a second run its own
// server.
const PORT = Number(process.env.E2E_PORT ?? '4173');

export default defineConfig({
	testDir: 'e2e',
	testMatch: '**/*.spec.ts',
	forbidOnly: process.env.CI !== undefined,
	retries: 0,
	reporter: [['list']],
	outputDir: 'test-results',
	use: { baseURL: `http://localhost:${PORT}`, trace: 'retain-on-failure' },
	webServer: {
		command: `node e2e/serve.ts ${PORT}`,
		url: `http://localhost:${PORT}`,
		reuseExistingServer: false
	},
	projects: [
		{ name: 'desktop', use: { ...devices['Desktop Chrome'] } },
		{ name: 'phone', use: { ...devices['Pixel 7'] } },
		{ name: 'safari', use: { ...devices['Desktop Safari'] } }
	]
});
