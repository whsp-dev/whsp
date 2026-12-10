<script lang="ts">
	import type { Snippet } from 'svelte';

	// A document's prose on the site (the legal pages, the docs): set as the landing sets its prose (Inter, muted, relaxed), with
	// headings, lists (squares, or numbers for steps), inline code and hairline tables in the site's look. [lang] marks a
	// document shown in another language than the page's (English on a translated page).
	let { lang, children }: { lang?: string; children: Snippet } = $props();
</script>

<div class="prose-text" {lang}>{@render children()}</div>

<style>
	.prose-text :global(h2) {
		margin-top: 2.5rem;
		font-size: 1.25rem;
		font-weight: 600;
		letter-spacing: -0.01em;
		line-height: 1.3;
		scroll-margin-top: 1rem;
	}
	.prose-text :global(h3) {
		margin-top: 1.5rem;
		font-size: 1rem;
		font-weight: 600;
	}
	.prose-text :global(:is(p, ul, ol)) {
		margin-top: 0.75rem;
		font-family: var(--font-sans-stack);
		font-size: 0.9375rem;
		line-height: 1.7;
		color: var(--fg-muted);
	}
	.prose-text :global(ul) {
		padding-left: 1.25rem;
		list-style: square;
	}
	.prose-text :global(ol) {
		padding-left: 1.75rem;
		list-style: decimal;
	}
	.prose-text :global(li) {
		margin-top: 0.4rem;
	}
	.prose-text :global(li::marker) {
		color: var(--accent-phosphor);
	}
	.prose-text :global(ol > li::marker) {
		font-family: var(--font-mono-stack);
	}
	.prose-text :global(strong) {
		font-weight: 600;
		color: var(--fg-primary);
	}
	.prose-text :global(code) {
		font-family: var(--font-mono-stack);
		font-size: 0.875em;
		color: var(--fg-primary);
	}
	.prose-text :global(.table-scroll) {
		margin-top: 1rem;
		overflow-x: auto;
		border: 1px solid var(--border-hairline);
	}
	.prose-text :global(.table-scroll:focus-visible) {
		outline: 2px solid var(--accent-phosphor);
		outline-offset: 2px;
	}
	.prose-text :global(table) {
		width: 100%;
		min-width: 40rem;
		border-collapse: collapse;
		font-family: var(--font-sans-stack);
		font-size: 0.875rem;
		line-height: 1.6;
	}
	.prose-text :global(:is(th, td)) {
		padding: 0.75rem 1rem;
		text-align: left;
		vertical-align: top;
	}
	.prose-text :global(:is(thead th, thead td)) {
		font-family: var(--font-mono-stack);
		font-size: 0.75rem;
		font-weight: 500;
		letter-spacing: 0.1em;
		text-transform: uppercase;
		color: var(--fg-muted);
		background: var(--bg-surface);
	}
	.prose-text :global(tbody :is(th, td)) {
		color: var(--fg-muted);
		border-top: 1px solid var(--border-hairline);
	}
	/* The first column names the row, whether a td or a row header (th scope="row"). */
	.prose-text :global(tbody :is(th, td):first-child) {
		font-weight: 500;
		color: var(--fg-primary);
	}
</style>
