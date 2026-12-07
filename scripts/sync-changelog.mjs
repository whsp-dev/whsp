#!/usr/bin/env node
// Writes the change log in changelog/ out for both clients (design/changelog.md): the web's releases with every locale's
// sentences (web/src/lib/changelog/releases.ts), and the app's as string resources (composeResources/values*/changelog.xml)
// with the list that points at them (mobile/shared/.../ui/changes/Releases.kt). Only released items are written: what is
// still unreleased ships in neither client. No output is edited by hand.
//
//   node scripts/sync-changelog.mjs            checks changelog/, then writes the outputs
//   node scripts/sync-changelog.mjs --check    writes nothing; fails if changelog/ is wrong or an output is out of date
//   node scripts/sync-changelog.mjs cut web    puts the web's unreleased items into today's release (UTC), then writes
//   node scripts/sync-changelog.mjs cut app    puts the app's into the release named by gradle.properties' whsp.version
//
// changelog/releases.json: `items`, every item ever, by id ({ kind, clients, notable }), in the order they were written;
// `releases`, newest first ({ client: "web" | "app", id, date, items: [ids] }). changelog/<locale>.json: { id: sentence }.
// Every locale has a sentence for every item and nothing else: the change log is never shown part-English.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const at = (path) => resolve(root, path);
const read = (path) => readFileSync(at(path), 'utf8');

const KINDS = ['new', 'better', 'fixed'];
const CLIENTS = ['web', 'android', 'ios'];
const GROUP = { web: ['web'], app: ['android', 'ios'] };
const ID = /^[a-z0-9]+(-[a-z0-9]+)*$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;
const VERSION = /^\d+\.\d+\.\d+$/;
const BASE = 'en-GB';
const LOCALES = JSON.parse(read('web/project.inlang/settings.json')).locales;
// The app's resource folders, as composeResources names them (docs/LOCALISATION.md).
const APP_FOLDER = { [BASE]: 'values', 'pt-BR': 'values-pt', 'zh-Hans': 'values-b+zh+Hans' };
const appFolder = (locale) => APP_FOLDER[locale] ?? `values-${locale}`;

const webPath = 'web/src/lib/changelog/releases.ts';
const kotlinPath = 'mobile/shared/src/commonMain/kotlin/dev/whsp/ui/changes/Releases.kt';
const xmlPath = (locale) => `mobile/shared/src/commonMain/composeResources/${appFolder(locale)}/changelog.xml`;

const log = JSON.parse(read('changelog/releases.json'));
const text = Object.fromEntries(LOCALES.map((locale) => [locale, JSON.parse(read(`changelog/${locale}.json`))]));

// ---- Checks ----

const problems = [];
const fail = (message) => problems.push(message);

for (const [id, item] of Object.entries(log.items)) {
	if (!ID.test(id)) fail(`item ${id}: an id is lower-case words joined by hyphens`);
	if (!KINDS.includes(item.kind)) fail(`item ${id}: kind is one of ${KINDS.join(', ')}`);
	if (!Array.isArray(item.clients) || item.clients.length === 0 || item.clients.some((c) => !CLIENTS.includes(c))) {
		fail(`item ${id}: clients are some of ${CLIENTS.join(', ')}`);
	}
	if (typeof item.notable !== 'boolean') fail(`item ${id}: notable is true or false`);
}
for (const locale of LOCALES) {
	for (const id of Object.keys(log.items)) {
		const sentence = text[locale][id];
		if (typeof sentence !== 'string' || sentence.trim() === '') fail(`changelog/${locale}.json: no sentence for ${id}`);
	}
	for (const id of Object.keys(text[locale])) {
		if (!(id in log.items)) fail(`changelog/${locale}.json: ${id} isn't an item in releases.json`);
	}
}
for (const group of Object.keys(GROUP)) {
	const releases = log.releases.filter((r) => r.client === group);
	const seen = new Set();
	releases.forEach((release, index) => {
		const name = `${group} release ${release.id}`;
		if (!(group === 'web' ? DATE : VERSION).test(release.id)) fail(`${name}: a web release is named by its date, the app's by its version`);
		if (!DATE.test(release.date)) fail(`${name}: date is YYYY-MM-DD`);
		const older = releases[index + 1];
		if (older && older.date > release.date) fail(`${name}: releases are newest first`);
		if (!Array.isArray(release.items) || release.items.length === 0) fail(`${name}: a release has items`);
		for (const id of release.items ?? []) {
			const item = log.items[id];
			if (!item) fail(`${name}: ${id} isn't an item`);
			else if (!item.clients.some((c) => GROUP[group].includes(c))) fail(`${name}: ${id} doesn't reach the ${group}`);
			if (seen.has(id)) fail(`${name}: ${id} is in two of the ${group}'s releases`);
			seen.add(id);
		}
	});
}
for (const release of log.releases) {
	if (!(release.client in GROUP)) fail(`release ${release.id}: client is web or app`);
}
if (problems.length > 0) {
	for (const problem of problems) console.log(problem);
	process.exit(1);
}

// ---- Cut ----

const released = (group) => new Set(log.releases.filter((r) => r.client === group).flatMap((r) => r.items));
const unreleased = (group) =>
	Object.keys(log.items).filter((id) => log.items[id].clients.some((c) => GROUP[group].includes(c)) && !released(group).has(id));

const command = process.argv[2];
if (command === 'cut') {
	const group = process.argv[3];
	if (!(group in GROUP)) {
		console.log('usage: node scripts/sync-changelog.mjs cut web|app');
		process.exit(2);
	}
	const items = unreleased(group);
	if (items.length === 0) {
		console.log(`Nothing to cut: the ${group} has no unreleased items.`);
		process.exit(1);
	}
	const today = new Date().toISOString().slice(0, 10);
	const id = group === 'web' ? today : read('gradle.properties').match(/^whsp\.version=(.+)$/m)?.[1].trim();
	if (!id) {
		console.log('gradle.properties has no whsp.version');
		process.exit(1);
	}
	const newest = log.releases.find((r) => r.client === group);
	if (newest?.id === id) {
		newest.items.push(...items);
	} else if (log.releases.some((r) => r.client === group && r.id === id)) {
		console.log(`The ${group} already has an older release ${id}: raise the version first.`);
		process.exit(1);
	} else {
		log.releases.unshift({ client: group, id, date: today, items });
	}
	writeFileSync(at('changelog/releases.json'), serialise(log), 'utf8');
	console.log(`Cut ${group} ${id}: ${items.join(', ')}`);
} else if (command !== undefined && command !== '--check') {
	console.log('usage: node scripts/sync-changelog.mjs [--check | cut web|app]');
	process.exit(2);
}

// releases.json as people edit it: one line per item, one per release.
function serialise({ items, releases }) {
	const itemLines = Object.entries(items).map(([id, item]) => `\t\t${JSON.stringify(id)}: ${inline(item)}`);
	const releaseLines = releases.map((release) => `\t\t${inline(release)}`);
	const block = (lines, open, close) => (lines.length === 0 ? `${open}${close}` : `${open}\n${lines.join(',\n')}\n\t${close}`);
	return `{\n\t"items": ${block(itemLines, '{', '}')},\n\t"releases": ${block(releaseLines, '[', ']')}\n}\n`;
}
function inline(value) {
	return JSON.stringify(value).replaceAll('":', '": ').replaceAll(',"', ', "').replace(/^\{/, '{ ').replace(/\}$/, ' }');
}

// ---- The web ----

const webReleases = log.releases.filter((r) => r.client === 'web');
const webIds = webReleases.flatMap((r) => r.items);
const ts = (value) => `'${value.replaceAll('\\', '\\\\').replaceAll("'", "\\'")}'`;
const web = [
	'// Generated from changelog/ by scripts/sync-changelog.mjs. Do not edit by hand: change the JSON and run the script.',
	"export type ChangeKind = 'new' | 'better' | 'fixed';",
	'',
	'export interface Change {',
	'\treadonly id: string;',
	'\treadonly kind: ChangeKind;',
	'\treadonly notable: boolean;',
	'}',
	'',
	'export interface Release {',
	'\t/** The release, named by its date: the web has no version a person sees. */',
	'\treadonly id: string;',
	'\treadonly date: string;',
	'\treadonly changes: readonly Change[];',
	'}',
	'',
	'/** The web\'s releases, newest first. */',
	`export const RELEASES: readonly Release[] = [${webReleases.length === 0 ? '' : '\n'}${webReleases
		.map(
			(r) =>
				`\t{\n\t\tid: ${ts(r.id)},\n\t\tdate: ${ts(r.date)},\n\t\tchanges: [\n${r.items
					.map((id) => `\t\t\t{ id: ${ts(id)}, kind: ${ts(log.items[id].kind)}, notable: ${log.items[id].notable} },\n`)
					.join('')}\t\t],\n\t},\n`
		)
		.join('')}];`,
	'',
	'/** Each change\'s sentence, by locale: every locale has every one. */',
	'export const SENTENCES: Readonly<Record<string, Readonly<Record<string, string>>>> = {',
	...LOCALES.map(
		(locale) =>
			`\t${ts(locale)}: {${webIds.length === 0 ? '' : '\n'}${webIds.map((id) => `\t\t${ts(id)}: ${ts(text[locale][id])},\n`).join('')}${webIds.length === 0 ? '' : '\t'}},`
	),
	'};',
	'',
].join('\n');

// ---- The app ----

const appReleases = log.releases.filter((r) => r.client === 'app');
const appIds = appReleases.flatMap((r) => r.items);
const resName = (id) => `changelog_${id.replaceAll('-', '_')}`;
const xmlText = (value) =>
	value.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll("'", "\\'").replaceAll('"', '\\"');
const xml = (locale) =>
	[
		'<?xml version="1.0" encoding="utf-8"?>',
		'<!-- Generated from changelog/ by scripts/sync-changelog.mjs. Do not edit by hand: change the JSON and run the script. -->',
		'<resources>',
		...appIds.map((id) => `    <string name="${resName(id)}">${xmlText(text[locale][id])}</string>`),
		'</resources>',
		'',
	].join('\n');
const kotlinString = (value) => `"${value.replaceAll('\\', '\\\\').replaceAll('"', '\\"').replaceAll('$', '\\$')}"`;
const platforms = (item) =>
	`setOf(${item.clients
		.filter((c) => c !== 'web')
		.map((c) => `ChangePlatform.${c === 'ios' ? 'Ios' : 'Android'}`)
		.join(', ')})`;
const kind = (item) => `ChangeKind.${item.kind[0].toUpperCase()}${item.kind.slice(1)}`;
const kotlin = [
	'// Generated from changelog/ by scripts/sync-changelog.mjs. Do not edit by hand: change the JSON and run the script.',
	'package dev.whsp.ui.changes',
	'',
	...(appIds.length === 0
		? []
		: ['import dev.whsp.ui.resources.Res', ...[...new Set(appIds)].map(resName).sort().map((name) => `import dev.whsp.ui.resources.${name}`), '']),
	"/** The app's releases, newest first, each change with the platforms it reaches. */",
	appReleases.length === 0
		? 'internal val RELEASES: List<Release> = emptyList()'
		: [
				'internal val RELEASES: List<Release> = listOf(',
				...appReleases.map((r) =>
					[
						'    Release(',
						`        version = ${kotlinString(r.id)},`,
						`        date = ${kotlinString(r.date)},`,
						'        changes = listOf(',
						...r.items.map(
							(id) =>
								[
									'            Change(',
									`                id = ${kotlinString(id)},`,
									`                kind = ${kind(log.items[id])},`,
									`                text = Res.string.${resName(id)},`,
									`                notable = ${log.items[id].notable},`,
									`                platforms = ${platforms(log.items[id])},`,
									'            ),',
								].join('\n')
						),
						'        ),',
						'    ),',
					].join('\n')
				),
				')',
			].join('\n'),
	'',
].join('\n');

// ---- Write or check ----

const outputs = [[webPath, web], [kotlinPath, kotlin], ...LOCALES.map((locale) => [xmlPath(locale), xml(locale)])];
const check = command === '--check';
let stale = false;
for (const [path, content] of outputs) {
	if (check) {
		let current = '';
		try {
			current = read(path);
		} catch {
			// Missing counts as out of date.
		}
		if (current !== content) {
			console.log(`${relative(root, at(path))} is out of date: run node scripts/sync-changelog.mjs`);
			stale = true;
		}
	} else {
		mkdirSync(dirname(at(path)), { recursive: true });
		writeFileSync(at(path), content, 'utf8');
	}
}
if (!check) console.log(`Wrote the change log: ${webReleases.length} web and ${appReleases.length} app releases`);
process.exit(stale ? 1 : 0);
