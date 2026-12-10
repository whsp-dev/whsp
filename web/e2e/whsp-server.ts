// A real whsp-server for the app's browser tests: `node e2e/whsp-server.ts <port>`, run by Playwright. It builds the release
// binary first unless the one on disk is newer than every source it's made from, serves web/build (WHSP_WEB_DIR) from a data
// directory made for this run, and deletes that directory when Playwright stops it.
import { spawn, spawnSync } from 'node:child_process';
import { existsSync, mkdtempSync, readdirSync, rmSync, statSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const WEB = join(import.meta.dirname, '..');
const REPO = join(WEB, '..');
const TARGETS: Record<string, string> = {
	'darwin-arm64': 'MacosArm64',
	'linux-x64': 'LinuxX64',
	'linux-arm64': 'LinuxArm64'
};

const target = TARGETS[`${process.platform}-${process.arch}`];
if (target === undefined) {
	console.error(`whsp-server: no Kotlin/Native target for ${process.platform}-${process.arch}`);
	process.exit(1);
}
const binary = join(
	REPO,
	'server/build/bin',
	target.charAt(0).toLowerCase() + target.slice(1),
	'releaseExecutable/whsp-server.kexe'
);

/** The newest modification time under [path], skipping build output. */
function newest(path: string): number {
	if (!existsSync(path)) return 0;
	const info = statSync(path);
	if (!info.isDirectory()) return info.mtimeMs;
	return readdirSync(path)
		.filter((name) => name !== 'build' && !name.startsWith('.'))
		.reduce((latest, name) => Math.max(latest, newest(join(path, name))), info.mtimeMs);
}

const sources = [
	'server/src',
	'server/build.gradle.kts',
	'core/src',
	'core/build.gradle.kts',
	'gradle',
	'build.gradle.kts'
];
const stale = !existsSync(binary) || statSync(binary).mtimeMs < Math.max(...sources.map((s) => newest(join(REPO, s))));
if (stale) {
	console.log(`whsp-server: building ${binary}`);
	const build = spawnSync('./gradlew', [`:server:linkReleaseExecutable${target}`, '--console=plain', '-q'], {
		cwd: REPO,
		stdio: 'inherit'
	});
	if (build.status !== 0) process.exit(build.status ?? 1);
}

const port = process.argv[2] ?? '4174';
const dataDir = mkdtempSync(join(tmpdir(), 'whsp-e2e-'));
// Only the settings named here: a WHSP_* variable from the shell (a Turnstile key, a closed sign-up) would change what's tested.
const env = Object.fromEntries(Object.entries(process.env).filter(([name]) => !name.startsWith('WHSP_')));
const server = spawn(binary, [], {
	stdio: 'inherit',
	env: {
		...env,
		WHSP_HOST: '127.0.0.1',
		WHSP_PORT: port,
		WHSP_DATA_DIR: dataDir,
		WHSP_WEB_DIR: join(WEB, 'build'),
		// Each test sends its own X-Forwarded-For, so the per-address rate limits count each test apart (e2e/app/fixtures.ts).
		WHSP_TRUSTED_PROXIES: '127.0.0.1',
		// The one account that may open /app/admin: e2e/ports.ts ADMIN_EMAIL (this script runs in Node alone, so it isn't imported).
		WHSP_ADMIN_EMAIL: 'admin@example.com',
		// Sells Pro, as whsp.dev does: e2e/ports.ts STRIPE_WEBHOOK_SECRET signs the tests' Stripe events (e2e/app/plan.spec.ts), and
		// the links are placeholders no test opens. Free's 5 topics, so a test can pause a topic without adding a hundred.
		WHSP_STRIPE_WEBHOOK_SECRET: 'whsec_e2e_not_a_secret',
		WHSP_STRIPE_MONTHLY_LINK: 'https://buy.stripe.com/test_monthly',
		WHSP_STRIPE_YEARLY_LINK: 'https://buy.stripe.com/test_yearly',
		WHSP_MAX_TOPICS: '5'
	}
});

server.on('exit', (code, signal) => {
	rmSync(dataDir, { recursive: true, force: true });
	process.exit(signal === null ? (code ?? 0) : 0);
});
for (const signal of ['SIGINT', 'SIGTERM'] as const) process.on(signal, () => server.kill('SIGTERM'));
