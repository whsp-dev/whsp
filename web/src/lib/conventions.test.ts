import { readdirSync, readFileSync } from 'node:fs';
import { join, relative } from 'node:path';
import { describe, expect, it } from 'vitest';

// The design system's "one look, one component" rule (AGENTS.md, Web), checked on the sources: a shared piece's classes written
// out by hand anywhere but in its component are a copy that will drift.

const SRC = join(import.meta.dirname, '..');

function sources(dir: string): string[] {
	return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
		const path = join(dir, entry.name);
		if (entry.isDirectory()) return sources(path);
		return /\.(svelte|ts)$/.test(entry.name) && !entry.name.endsWith('.test.ts') ? [path] : [];
	});
}

/** Source files, relative to web/, whose text contains [needle]. */
function filesWith(needle: string): string[] {
	return sources(SRC)
		.filter((path) => readFileSync(path, 'utf8').includes(needle))
		.map((path) => relative(join(SRC, '..'), path))
		.sort();
}

describe('one look one component', () => {
	it('blinks a cursor only in the cursor component', () => {
		expect(filesWith('cursor-blink')).toEqual([
			'src/lib/components/app/Cursor.svelte',
			// The topics page's terminal block, left as it was while the web inbox moves the file (PLAN.md W7). Its new path is
			// not on this list: the merge fails here until the block uses <Cursor />.
			'src/routes/app/+page.svelte'
		]);
	});
});
