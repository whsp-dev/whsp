import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';

// The web and the app are one product (design/PARITY.md): every web component has its row in design/LANGUAGE.md's Components
// table, saying what the app has instead (or "None" and why), and every page of the web app its row in PARITY.md's Screens table.
// The app's TwinsTest checks its side the same way. Neither can tell whether two twins look alike: that's PARITY.md's steps.

const WEB = join(import.meta.dirname, '..', '..');
const COMPONENTS = join(WEB, 'src', 'lib', 'components');
const APP_ROUTES = join(WEB, 'src', 'routes', 'app');
const DESIGN = join(WEB, '..', 'design');

/** The rows of the Markdown table whose header starts with [header], each a list of its cells. */
function table(file: string, header: string): string[][] {
	const text = readFileSync(join(DESIGN, file), 'utf8');
	const lines = text.split('\n');
	const start = lines.findIndex((line) => line.startsWith(header));
	expect(start, `${file} has a table headed ${header}`).toBeGreaterThanOrEqual(0);
	const rows: string[][] = [];
	for (const line of lines.slice(start + 2)) {
		if (!line.startsWith('|')) break;
		rows.push(
			line
				.slice(1, -1)
				.split('|')
				.map((cell) => cell.trim())
		);
	}
	return rows;
}

/** What a cell names in backticks. */
function named(cell: string): string[] {
	return [...cell.matchAll(/`([^`]+)`/g)].map((match) => match[1] ?? '');
}

/** The components, as the table names them: `app/X.svelte`, `site/X.svelte`, `X.svelte`, or `ui/<name>/` for a primitive. */
function components(): string[] {
	const svelte = (folder: string) =>
		readdirSync(join(COMPONENTS, folder))
			.filter((name) => name.endsWith('.svelte'))
			.map((name) => (folder === '' ? name : `${folder}/${name}`));
	const primitives = readdirSync(join(COMPONENTS, 'ui'), { withFileTypes: true })
		.filter((entry) => entry.isDirectory())
		.map((entry) => `ui/${entry.name}/`);
	return [...svelte(''), ...svelte('app'), ...svelte('site'), ...primitives];
}

describe('every web component has its row in the components table', () => {
	const rows = table('LANGUAGE.md', '| Component | Web | Compose');
	const webNames = rows.flatMap((row) => named(row[1] ?? ''));

	it('names each component the web has', () => {
		const missing = components().filter(
			(component) => !webNames.some((name) => name === component || name.startsWith(component))
		);
		expect(missing, 'add each to design/LANGUAGE.md, Components, with its app twin or None and why').toEqual([]);
	});

	it('names no web component that is gone', () => {
		const gone = webNames
			.filter((name) => name.endsWith('.svelte') || name.startsWith('ui/'))
			.filter((name) => !existsSync(join(COMPONENTS, name)));
		expect(gone, 'rename or remove these in design/LANGUAGE.md, Components').toEqual([]);
	});

	it('says what each side has in every row', () => {
		const empty = rows.filter((row) => row.length < 4 || row[1] === '' || row[2] === '').map((row) => row[0]);
		expect(empty, 'each row says what the web and the app have, or None').toEqual([]);
	});
});

describe('every page of the web app has its row in the screens table', () => {
	const rows = table('PARITY.md', '| Web (`web/src/routes/app/`)');
	const webNames = rows.flatMap((row) => named(row[0] ?? ''));
	const pages = [
		'+page.svelte',
		...readdirSync(APP_ROUTES, { withFileTypes: true })
			.filter((entry) => entry.isDirectory())
			.map((entry) => `${entry.name}/`)
	];

	it('names each page', () => {
		const missing = pages.filter((page) => !webNames.includes(page));
		expect(missing, 'add each to design/PARITY.md, Screens, with what the app has').toEqual([]);
	});

	it('names no page that is gone', () => {
		const gone = webNames.filter((name) => !existsSync(join(APP_ROUTES, name)));
		expect(gone, 'rename or remove these in design/PARITY.md, Screens').toEqual([]);
	});
});
