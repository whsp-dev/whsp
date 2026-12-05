import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { APP_URL } from '../ports';
import { addTopic, expect, PASSWORD, signUp, test } from './fixtures';
import { buildCli, CLI_RUNS_HERE, runCli, startCli } from './whsp-cli';

// W6 end to end: the real `whsp login` signs in through /app/pair on the real whsp-server serving web/build, then publishes by
// name to a topic the browser made. The CLI is the same whichever browser approves it, so one browser runs this.

test.skip(
	({ browserName, isMobile }) => browserName !== 'chromium' || isMobile,
	'The CLI does not depend on the browser: desktop Chromium is enough'
);
test.skip(!CLI_RUNS_HERE, 'The CLI these tests build is the macOS arm64 release binary');

test.beforeAll(() => {
	// A cold Kotlin/Native release link takes minutes.
	test.setTimeout(15 * 60_000);
	buildCli();
});

test('whsp login is approved on the pair page and publishes to a topic made here', async ({ page }) => {
	const { email } = await signUp(page);
	await addTopic(page, 'alerts');
	const configDir = mkdtempSync(join(tmpdir(), 'whsp-cli-e2e-'));
	const login = startCli(['login', '--server', APP_URL, '--name', 'build-box', '--no-browser'], configDir);
	try {
		const url = await login.line(/^\s+(http:\/\/\S+\/app\/pair\?code=\S+#pub=\S+)$/);
		const code = await login.line(/shows the code (\S{4}-\S{4})\./);
		await page.goto(url);
		await expect(page.getByRole('heading', { level: 1, name: 'Unlock your vault' })).toBeVisible();
		await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
		await page.getByRole('button', { name: 'Unlock' }).click();
		await expect(page.getByTestId('pair-code')).toHaveText(code);
		await expect(page.getByTestId('pair-device')).toHaveText('build-box');
		await page.getByRole('button', { name: 'Approve sign-in' }).click();
		await expect(page.getByRole('heading', { level: 1, name: 'Sign-in approved' })).toBeVisible();

		const signedIn = await login.done;
		expect(signedIn.code, signedIn.stderr).toBe(0);
		expect(signedIn.stdout).toContain(`Signed in as ${email} on ${APP_URL} (1 topic)`);

		const whoami = await runCli(['whoami', '--check'], configDir);
		expect(whoami.code, whoami.stderr).toBe(0);
		expect(whoami.stdout).toMatch(/device\s+build-box/);

		const published = await runCli(['pub', 'alerts', 'backup finished'], configDir);
		expect(published.code, published.stderr).toBe(0);
		expect(published.stdout).toMatch(/^published \S+/);
	} finally {
		login.kill();
		rmSync(configDir, { recursive: true, force: true });
	}
});
