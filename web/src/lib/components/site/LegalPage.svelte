<script lang="ts">
	import type { Snippet } from 'svelte';
	import NavLink from '$lib/components/site/NavLink.svelte';
	import RepoNavLink from '$lib/components/site/RepoNavLink.svelte';
	import PageHead from '$lib/components/site/PageHead.svelte';
	import SiteFooter from '$lib/components/site/SiteFooter.svelte';
	import SiteHeader from '$lib/components/site/SiteHeader.svelte';
	import { isBaseLocale } from '$lib/i18n';
	import { m } from '$lib/paraglide/messages';
	import { baseLocale, getLocale } from '$lib/paraglide/runtime';
	import { siteHref } from '$lib/site/href';
	import { legal } from '$lib/site/legal';

	// A legal page of the site (the Privacy Policy, the Terms of Service, deleting an account): the site's header and footer
	// around a column of prose, set as the landing sets its prose (Inter, muted, relaxed), with headings, lists (squares, or
	// numbers for steps) and hairline tables in the site's look.
	let { title, description, children }: { title: string; description: string; children: Snippet } = $props();

	// In the page's locale, not dateLocale(): the page is prerendered, so the browser's variant would differ on hydration. UTC,
	// so a date-only ISO string is the same day in every time zone.
	const updated = new Date(legal.updated).toLocaleDateString(getLocale(), {
		day: 'numeric',
		month: 'long',
		year: 'numeric',
		timeZone: 'UTC'
	});
	const englishOnly = $derived(!isBaseLocale());
</script>

<PageHead title={m.page_title({ page: title })} {description} />

<div class="flex min-h-dvh flex-col">
	<SiteHeader logoHref={siteHref('/')}>
		{#snippet nav()}
			<NavLink class="hidden sm:inline" href={siteHref('/privacy')}>{m.legal_nav_privacy()}</NavLink>
			<NavLink class="hidden sm:inline" href={siteHref('/terms')}>{m.legal_nav_terms()}</NavLink>
			<RepoNavLink>{m.legal_nav_github()}</RepoNavLink>
		{/snippet}
	</SiteHeader>

	<main class="mx-auto w-full max-w-5xl flex-1 px-4 py-10 sm:py-14">
		<div class="max-w-3xl">
			<h1 class="text-[clamp(1.5rem,5vw,3rem)] leading-[1.1] font-semibold tracking-tight wrap-break-word hyphens-auto">
				{title}
			</h1>
			<p class="mt-3 text-xs tracking-widest text-fg-muted uppercase">{m.legal_updated({ date: updated })}</p>
			{#if englishOnly}
				<p
					class="mt-4 border border-dashed border-hairline px-3 py-2 font-sans text-sm text-fg-muted"
					data-testid="legal-english-only"
				>
					{m.legal_english_only()}
				</p>
			{/if}
			<div class="legal" lang={englishOnly ? baseLocale : undefined}>
				{@render children()}
			</div>
		</div>
	</main>

	<SiteFooter />
</div>

<style>
	.legal :global(h2) {
		margin-top: 2.5rem;
		font-size: 1.25rem;
		font-weight: 600;
		letter-spacing: -0.01em;
		line-height: 1.3;
		scroll-margin-top: 1rem;
	}
	.legal :global(h3) {
		margin-top: 1.5rem;
		font-size: 1rem;
		font-weight: 600;
	}
	.legal :global(:is(p, ul, ol)) {
		margin-top: 0.75rem;
		font-family: var(--font-sans-stack);
		font-size: 0.9375rem;
		line-height: 1.7;
		color: var(--fg-muted);
	}
	.legal :global(ul) {
		padding-left: 1.25rem;
		list-style: square;
	}
	.legal :global(ol) {
		padding-left: 1.75rem;
		list-style: decimal;
	}
	.legal :global(li) {
		margin-top: 0.4rem;
	}
	.legal :global(li::marker) {
		color: var(--accent-phosphor);
	}
	.legal :global(ol > li::marker) {
		font-family: var(--font-mono-stack);
	}
	.legal :global(strong) {
		font-weight: 600;
		color: var(--fg-primary);
	}
	.legal :global(code) {
		font-family: var(--font-mono-stack);
		font-size: 0.875em;
		color: var(--fg-primary);
	}
	.legal :global(.table-scroll) {
		margin-top: 1rem;
		overflow-x: auto;
		border: 1px solid var(--border-hairline);
	}
	.legal :global(.table-scroll:focus-visible) {
		outline: 2px solid var(--accent-phosphor);
		outline-offset: 2px;
	}
	.legal :global(table) {
		width: 100%;
		min-width: 40rem;
		border-collapse: collapse;
		font-family: var(--font-sans-stack);
		font-size: 0.875rem;
		line-height: 1.6;
	}
	.legal :global(:is(th, td)) {
		padding: 0.75rem 1rem;
		text-align: left;
		vertical-align: top;
	}
	.legal :global(:is(thead th, thead td)) {
		font-family: var(--font-mono-stack);
		font-size: 0.75rem;
		font-weight: 500;
		letter-spacing: 0.1em;
		text-transform: uppercase;
		color: var(--fg-muted);
		background: var(--bg-surface);
	}
	.legal :global(tbody :is(th, td)) {
		color: var(--fg-muted);
		border-top: 1px solid var(--border-hairline);
	}
	/* The first column names the row, whether a td or a row header (th scope="row"). */
	.legal :global(tbody :is(th, td):first-child) {
		font-weight: 500;
		color: var(--fg-primary);
	}
</style>
