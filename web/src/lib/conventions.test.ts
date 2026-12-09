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
		expect(filesWith('cursor-blink')).toEqual(['src/lib/components/app/Cursor.svelte']);
	});
});

/** For each spinner in [text]: the `{#if}` block it sits in, from that `{#if` to its `{/if}`. */
function spinnerBlocks(text: string): string[] {
	const blocks: string[] = [];
	for (let at = text.indexOf('<LoaderCircle'); at !== -1; at = text.indexOf('<LoaderCircle', at + 1)) {
		const start = text.lastIndexOf('{#if', at);
		const end = text.indexOf('{/if}', at);
		if (start !== -1 && end !== -1) blocks.push(text.slice(start, end));
	}
	return blocks;
}

describe('a busy button keeps its size', () => {
	// design/LANGUAGE.md, Busy: a button that can be busy has an icon, and its spinner takes the icon's place. A spinner only added
	// (`{#if busy}<LoaderCircle />{/if}`, no `{:else}` with the icon) widens the button as it appears.
	it('swaps its spinner for an icon rather than adding one', () => {
		// Busy is the status line beside a form's button, not a button: its spinner shows with its words.
		const added = sources(SRC).filter(
			(path) =>
				!path.endsWith('Busy.svelte') &&
				spinnerBlocks(readFileSync(path, 'utf8')).some((block) => !block.includes('{:else'))
		);
		expect(added.map((path) => relative(join(SRC, '..'), path))).toEqual([]);
	});
});
