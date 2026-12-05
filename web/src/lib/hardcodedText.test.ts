import { readdirSync, readFileSync } from 'node:fs';
import { join, relative, sep } from 'node:path';
import { parse } from 'svelte/compiler';
import { describe, expect, it } from 'vitest';

// Every word a person reads comes from messages/<locale>.json through `m` (AGENTS.md, Web), so the site and the app can be
// translated: the web's twin of the mobile app's HardcodedTextTest. This reads every component's template and fails on words
// written in it: text, the attributes and props that carry words, and string literals shown as text.

const WEB = join(import.meta.dirname, '..', '..');
const SRC = join(WEB, 'src');

/** Folders whose templates may hold words: generated code, shadcn-svelte's parts, and per-locale documents (src/lib/i18n.ts). */
const EXEMPT = ['src/lib/paraglide/', 'src/lib/components/ui/', 'src/lib/content/'];

/** Elements whose content is code, never translated. Any other element or component says so with `translate="no"`. */
const CODE_ELEMENTS = new Set(['code', 'kbd', 'pre', 'samp', 'script', 'style']);

/** Attributes and props that carry words to a person, on any element or component. */
const WORDY_ATTRIBUTES = new Set([
	'aria-label',
	'aria-description',
	'aria-placeholder',
	'aria-roledescription',
	'aria-valuetext',
	'alt',
	'title',
	'placeholder',
	'label',
	'description',
	'heading',
	'summary',
	'message'
]);

/** Text that is a name, the same in every language. */
const NAMES = new Set(['whsp', 'ntfy']);

const WORD = /\p{L}/u;

type Node = Record<string, unknown> & { type: string; start?: number };

function isNode(value: unknown): value is Node {
	return typeof value === 'object' && value !== null && typeof (value as { type?: unknown }).type === 'string';
}

function components(dir: string): string[] {
	return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
		const path = join(dir, entry.name);
		if (entry.isDirectory()) return components(path);
		return entry.name.endsWith('.svelte') ? [path] : [];
	});
}

function wordy(text: string): boolean {
	const trimmed = text.trim();
	return WORD.test(trimmed) && !NAMES.has(trimmed);
}

/**
 * The words in an expression that is shown as is: string literals, also through `a ? 'x' : 'y'`, `a || 'x'`, `'x' + a` and
 * template literals. A call's arguments are its own business: `m.key({ command: 'whsp sub' })` passes code to a message.
 */
function literalWords(expression: unknown): string[] {
	if (!isNode(expression)) return [];
	switch (expression.type) {
		case 'Literal':
			return typeof expression.value === 'string' && wordy(expression.value) ? [expression.value] : [];
		case 'TemplateLiteral': {
			const quasis = expression.quasis as { value: { cooked: string | null } }[];
			const words = quasis.map((quasi) => quasi.value.cooked ?? '').filter(wordy);
			const inner = (expression.expressions as unknown[]).flatMap(literalWords);
			return [...words, ...inner];
		}
		case 'ConditionalExpression':
			return [...literalWords(expression.consequent), ...literalWords(expression.alternate)];
		case 'LogicalExpression':
		case 'BinaryExpression':
			return [...literalWords(expression.left), ...literalWords(expression.right)];
		default:
			return [];
	}
}

/** "file:line  text" for every word written into the template [source] of [file]. */
function hardcodedText(source: string, file: string): string[] {
	const found: string[] = [];
	const report = (node: Node, text: string) => {
		const line = source.slice(0, node.start ?? 0).split('\n').length;
		found.push(`${file}:${String(line)}  ${text.replace(/\s+/g, ' ').trim()}`);
	};

	const attribute = (node: Node) => {
		if (!WORDY_ATTRIBUTES.has(node.name as string) && !(node.name === 'content')) return;
		const value = node.value;
		const parts = Array.isArray(value) ? value : [value];
		for (const part of parts) {
			if (!isNode(part)) continue;
			if (part.type === 'Text' && wordy(part.data as string)) report(part, part.data as string);
			if (part.type === 'ExpressionTag') for (const words of literalWords(part.expression)) report(part, words);
		}
	};

	const walk = (value: unknown, inCode: boolean, parent: Node | null) => {
		if (Array.isArray(value)) {
			for (const item of value) walk(item, inCode, parent);
			return;
		}
		if (!isNode(value)) return;
		const node = value;
		switch (node.type) {
			case 'Text':
				if (!inCode && wordy(node.data as string)) report(node, node.data as string);
				return;
			case 'ExpressionTag':
				if (!inCode) for (const words of literalWords(node.expression)) report(node, words);
				return;
			case 'Attribute':
				// <meta content> carries words only for a description; other <meta>s carry settings.
				if (node.name === 'content' && !isDescription(parent)) return;
				attribute(node);
				return;
			case 'Script':
			case 'StyleSheet':
			case 'StyleDirective':
				return;
		}
		const code =
			inCode || (node.type === 'RegularElement' && CODE_ELEMENTS.has(node.name as string)) || untranslated(node);
		if (code && Array.isArray(node.attributes)) {
			walk(node.fragment, true, node);
			return;
		}
		for (const [key, child] of Object.entries(node)) {
			if (key === 'metadata' || key === 'parent') continue;
			walk(child, code, node);
		}
	};

	const ast = parse(source, { modern: true });
	walk(ast.fragment, false, null);
	return found;
}

/** An element or component marked `translate="no"`: its text and attributes are code or names, never translated. */
function untranslated(node: Node): boolean {
	const attributes = node.attributes;
	if (!Array.isArray(attributes)) return false;
	return (attributes as Node[]).some((attribute) => {
		const value = attribute.value;
		return (
			attribute.name === 'translate' &&
			Array.isArray(value) &&
			isNode(value[0]) &&
			value[0].type === 'Text' &&
			value[0].data === 'no'
		);
	});
}

function isDescription(element: Node | null): boolean {
	if (element?.type !== 'RegularElement' || element.name !== 'meta') return false;
	return (element.attributes as Node[]).some((attribute) => {
		const value = attribute.value;
		return (
			attribute.name === 'name' &&
			Array.isArray(value) &&
			isNode(value[0]) &&
			value[0].type === 'Text' &&
			value[0].data === 'description'
		);
	});
}

describe('hardcoded text', () => {
	it('writes no words in a template outside the exempt folders', () => {
		const found = components(SRC).flatMap((path) => {
			const file = relative(WEB, path).split(sep).join('/');
			return EXEMPT.some((folder) => file.startsWith(folder)) ? [] : hardcodedText(readFileSync(path, 'utf8'), file);
		});
		expect(found).toEqual([]);
	});

	it('finds words in text attributes and shown literals but not in code or message inputs', () => {
		const sample = `<p>Hello</p>
<button aria-label="Close" title={open ? 'Hide' : 'Show'}>{'Saved'}</button>
<code>whsp sub</code><span class="flex gap-2">{m.key({ command: 'whsp pub' })}</span><b>whsp</b><dt translate="no">topic_id</dt>
<input translate="no" placeholder="whsp_rec_…" /><li style:height="{h}px"></li>
<svelte:head><title>Inbox · whsp</title><meta name="description" content="About" /><meta name="color-scheme" content="dark light" /></svelte:head>`;
		expect(hardcodedText(sample, 'Sample.svelte')).toEqual([
			'Sample.svelte:1  Hello',
			'Sample.svelte:2  Close',
			'Sample.svelte:2  Hide',
			'Sample.svelte:2  Show',
			'Sample.svelte:2  Saved',
			'Sample.svelte:5  Inbox · whsp',
			'Sample.svelte:5  About'
		]);
	});
});
