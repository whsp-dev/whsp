import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import type { Plugin } from 'vite';

/** Where the build writes the notices: the root of build/, served as /third-party-licences.txt. */
export const LICENCES_FILE = 'third-party-licences.txt';

/** A piece of third-party software in the build, with the licence it comes under and that licence's full text. */
export interface Notice {
	name: string;
	version: string;
	licence: string;
	/** Where it is in the build, when it isn't simply an npm package the bundler took in. */
	note?: string;
	text: string;
}

/** The npm package a file in node_modules belongs to, by name, and its folder; undefined for anything else. */
export function packageOf(id: string): { name: string; dir: string } | undefined {
	const path = (id.startsWith('\0') ? id.slice(1) : id).split('?')[0] ?? '';
	const marker = '/node_modules/';
	const at = path.lastIndexOf(marker);
	if (at < 0) return undefined;
	const start = at + marker.length;
	const [first, second] = path.slice(start).split('/');
	if (first === undefined || first === '') return undefined;
	const name = first.startsWith('@') ? (second ? `${first}/${second}` : undefined) : first;
	return name === undefined ? undefined : { name, dir: path.slice(0, start) + name };
}

/** The packages a stylesheet imports by name (`@import 'tailwindcss';`), which reach the build as CSS rather than as modules. */
export function cssImports(css: string): string[] {
	return [...css.matchAll(/@import\s+['"]([^'"./][^'"]*)['"]/g)].flatMap((match) => (match[1] ? [match[1]] : []));
}

/** The text of the notices file: the list first, then each notice with its licence text. */
export function renderNotices(notices: Notice[]): string {
	const sorted = [...notices].sort((a, b) => a.name.localeCompare(b.name));
	const heading = (n: Notice) => `${[n.name, n.version].filter(Boolean).join(' ')} (${n.licence})`;
	const rule = '-'.repeat(78);
	return [
		'Third-party software in the whsp website and web app',
		'',
		'They include the following software, each under the licence named. The licence texts follow the list.',
		'',
		...sorted.map((n) => `  ${heading(n)}${n.note ? `: ${n.note}` : ''}`),
		...sorted.flatMap((n) => ['', rule, heading(n), rule, '', n.text.trim()]),
		''
	].join('\n');
}

/** The notice of the package in [dir]: its name, version and licence from package.json, and the text of its licence file. */
export function packageNotice(dir: string, note?: string): Notice {
	const manifest = JSON.parse(readFileSync(join(dir, 'package.json'), 'utf8')) as {
		name?: string;
		version?: string;
		license?: string;
	};
	const name = manifest.name ?? dir;
	const file = readdirSync(dir).find((f) => /^(licen[cs]e|copying)(\.(md|txt))?$/i.test(f));
	if (file === undefined) throw new Error(`third-party licences: ${name} has no licence file in ${dir}`);
	const notice: Notice = {
		name,
		version: manifest.version ?? '',
		licence: manifest.license ?? 'see the text below',
		text: readFileSync(join(dir, file), 'utf8')
	};
	if (note !== undefined) notice.note = note;
	return notice;
}

export interface Options {
	/** The app's root stylesheet, whose named imports are bundled as CSS. */
	stylesheet: string;
	/** The node_modules folder those imports resolve from. */
	nodeModules: string;
	/** Third-party code that isn't an npm package in the bundle: code copied or generated into the app. */
	extra: (moduleIds: string[]) => Notice[];
}

/**
 * Writes /third-party-licences.txt into the client build: every npm package whose code or files the bundle holds (its JavaScript
 * modules, its assets such as fonts, and the packages the stylesheet imports), plus [Options.extra]. A package without a licence
 * file fails the build, so nothing ships uncredited.
 */
export function thirdPartyLicences(options: Options): Plugin {
	return {
		name: 'whsp-third-party-licences',
		apply: 'build',
		generateBundle(_, bundle) {
			if (this.environment.config.consumer !== 'client') return;
			const dirs = new Map<string, string>();
			const moduleIds: string[] = [];
			const add = (id: string) => {
				const found = packageOf(id);
				if (found) dirs.set(found.name, found.dir);
			};
			for (const output of Object.values(bundle)) {
				if (output.type === 'chunk') {
					moduleIds.push(...output.moduleIds);
					output.moduleIds.forEach(add);
				} else {
					output.originalFileNames.forEach(add);
				}
			}
			for (const name of cssImports(readFileSync(options.stylesheet, 'utf8'))) {
				const root = name.startsWith('@') ? name.split('/').slice(0, 2).join('/') : (name.split('/')[0] ?? name);
				dirs.set(root, join(options.nodeModules, root));
			}
			const notices = [...dirs.values()].map((dir) => packageNotice(dir));
			this.emitFile({
				type: 'asset',
				fileName: LICENCES_FILE,
				source: renderNotices([...notices, ...options.extra(moduleIds)])
			});
		}
	};
}
