<script lang="ts">
	import type { Snippet } from 'svelte';
	import NavLink from '$lib/components/site/NavLink.svelte';
	import RepoNavLink from '$lib/components/site/RepoNavLink.svelte';
	import PageHead from '$lib/components/site/PageHead.svelte';
	import Prose from '$lib/components/site/Prose.svelte';
	import SiteFooter from '$lib/components/site/SiteFooter.svelte';
	import SiteHeader from '$lib/components/site/SiteHeader.svelte';
	import { isBaseLocale } from '$lib/i18n';
	import { m } from '$lib/paraglide/messages';
	import { baseLocale, getLocale } from '$lib/paraglide/runtime';
	import { siteHref } from '$lib/site/href';
	import { legal } from '$lib/site/legal';

	// A legal page of the site (the Privacy Policy, the Terms of Service, deleting an account): the site's header and footer
	// around a column of prose (Prose).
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
			<Prose lang={englishOnly ? baseLocale : undefined}>{@render children()}</Prose>
		</div>
	</main>

	<SiteFooter />
</div>
