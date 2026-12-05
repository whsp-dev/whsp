// The real `whsp` CLI for the app's browser tests: the release binary (built first when it is older than any source it's made from),
// run with its own config directory and none of the shell's WHSP_* settings.
import { spawn, spawnSync } from 'node:child_process';
import { existsSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';

const REPO = join(import.meta.dirname, '..', '..', '..');
const BINARY = join(REPO, 'cli/build/bin/macosArm64/releaseExecutable/whsp.kexe');
const SOURCES = ['cli/src', 'cli/build.gradle.kts', 'core/src', 'core/build.gradle.kts', 'gradle', 'build.gradle.kts'];

/** Whether this machine builds the CLI the tests run: the release link here is macOS on Apple silicon. */
export const CLI_RUNS_HERE = process.platform === 'darwin' && process.arch === 'arm64';

/** The newest modification time under [path], skipping build output. */
function newest(path: string): number {
	if (!existsSync(path)) return 0;
	const info = statSync(path);
	if (!info.isDirectory()) return info.mtimeMs;
	return readdirSync(path)
		.filter((name) => name !== 'build' && !name.startsWith('.'))
		.reduce((latest, name) => Math.max(latest, newest(join(path, name))), info.mtimeMs);
}

/** Links the CLI when the binary on disk is missing or older than its sources. A cold link takes minutes. */
export function buildCli(): void {
	const built = existsSync(BINARY) ? statSync(BINARY).mtimeMs : 0;
	if (built >= Math.max(...SOURCES.map((s) => newest(join(REPO, s))))) return;
	const result = spawnSync('./gradlew', [':cli:linkReleaseExecutableMacosArm64', '--console=plain', '-q'], {
		cwd: REPO,
		stdio: 'inherit'
	});
	if (result.status !== 0) throw new Error(`building the whsp CLI failed (exit ${String(result.status)})`);
}

export interface CliResult {
	code: number | null;
	stdout: string;
	stderr: string;
}

/** A `whsp` command still running: what it has written so far, and its result once it exits. */
export interface RunningCli {
	/** The first stderr line matching [pattern], once the CLI writes it; its first group when it has one. */
	line(pattern: RegExp, timeoutMs?: number): Promise<string>;
	readonly done: Promise<CliResult>;
	kill(): void;
}

export function startCli(args: string[], configDir: string): RunningCli {
	const env = Object.fromEntries(Object.entries(process.env).filter(([name]) => !name.startsWith('WHSP_')));
	const child = spawn(BINARY, args, {
		env: { ...env, HOME: configDir, XDG_CONFIG_HOME: configDir },
		stdio: ['ignore', 'pipe', 'pipe']
	});
	let stdout = '';
	let stderr = '';
	child.stdout.on('data', (chunk: Buffer) => (stdout += chunk.toString()));
	child.stderr.on('data', (chunk: Buffer) => (stderr += chunk.toString()));
	const done = new Promise<CliResult>((resolve) => child.on('close', (code) => resolve({ code, stdout, stderr })));
	return {
		done,
		kill: () => child.kill('SIGTERM'),
		line: (pattern, timeoutMs = 10_000) =>
			new Promise((resolve, reject) => {
				const look = () => {
					for (const text of stderr.split('\n')) {
						const match = pattern.exec(text);
						if (match !== null) return match[1] ?? match[0];
					}
					return null;
				};
				const stop = (outcome: () => void) => {
					clearTimeout(timer);
					child.stderr.off('data', onData);
					outcome();
				};
				const onData = () => {
					const found = look();
					if (found !== null) stop(() => resolve(found));
				};
				const missing = () => reject(new Error(`whsp ${args.join(' ')} never wrote ${String(pattern)}:\n${stderr}`));
				const timer = setTimeout(() => stop(missing), timeoutMs);
				child.stderr.on('data', onData);
				void done.then(() => {
					const found = look();
					stop(found === null ? missing : () => resolve(found));
				});
				onData();
			})
	};
}

export async function runCli(args: string[], configDir: string): Promise<CliResult> {
	return startCli(args, configDir).done;
}
