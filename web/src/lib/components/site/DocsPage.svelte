<script lang="ts">
	import PageHead from '$lib/components/site/PageHead.svelte';
	import Prose from '$lib/components/site/Prose.svelte';
	import RepoNavLink from '$lib/components/site/RepoNavLink.svelte';
	import NavLink from '$lib/components/site/NavLink.svelte';
	import SiteFooter from '$lib/components/site/SiteFooter.svelte';
	import SiteHeader from '$lib/components/site/SiteHeader.svelte';
	import { m } from '$lib/paraglide/messages';
	import { baseLocale } from '$lib/paraglide/runtime';
	import { DOCS, docsDocument, type DocsPage } from '$lib/site/docs';
	import { siteHref } from '$lib/site/href';

	// A page of the docs: the site's header and footer, the docs' pages in a column beside the text (above it on a phone), the
	// page's document as prose, then the pages before and after it. A document not yet translated shows in English, said so.
	let { page }: { page: DocsPage['path'] } = $props();

	const index = $derived(DOCS.findIndex((doc) => doc.path === page));
	const current = $derived(DOCS[index]);
	const previous = $derived(index > 0 ? DOCS[index - 1] : undefined);
	const next = $derived(DOCS[index + 1]);
	const shown = $derived(current === undefined ? undefined : docsDocument(current.file));
	const englishOnly = $derived(shown?.translated === false);
</script>

{#if current}
	<PageHead title={m.page_title({ page: current.title() })} description={current.description()} />
{/if}

<div class="flex min-h-dvh flex-col">
	<SiteHeader logoHref={siteHref('/')}>
		{#snippet nav()}
			<NavLink class="hidden sm:inline" href={siteHref('/docs')}>{m.site_nav_docs()}</NavLink>
			<RepoNavLink>{m.legal_nav_github()}</RepoNavLink>
		{/snippet}
	</SiteHeader>

	<div
		class="mx-auto grid w-full max-w-5xl flex-1 gap-8 px-4 py-10 sm:py-14 lg:grid-cols-[13rem_minmax(0,1fr)] lg:gap-12"
	>
		<nav aria-label={m.docs_nav_label()} class="lg:sticky lg:top-6 lg:self-start">
			<ul class="grid gap-1 border border-hairline bg-surface p-2 text-sm lg:border-0 lg:bg-transparent lg:p-0">
				{#each DOCS as doc (doc.path)}
					<li>
						<a
							href={siteHref(doc.path)}
							aria-current={doc.path === page ? 'page' : undefined}
							class={[
								'block border-l-2 py-1 pl-3 focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none',
								doc.path === page
									? 'border-phosphor font-semibold text-fg'
									: 'border-transparent text-fg-muted hover:text-fg'
							]}
						>
							{doc.title()}
						</a>
					</li>
				{/each}
			</ul>
		</nav>

		<main class="max-w-3xl min-w-0">
			{#if current}
				<h1
					class="text-[clamp(1.5rem,5vw,3rem)] leading-[1.1] font-semibold tracking-tight wrap-break-word hyphens-auto"
				>
					{current.title()}
				</h1>
			{/if}
			{#if englishOnly}
				<p
					class="mt-4 border border-dashed border-hairline px-3 py-2 font-sans text-sm text-fg-muted"
					data-testid="docs-english-only"
				>
					{m.docs_english_only()}
				</p>
			{/if}
			{#if shown}
				<Prose lang={englishOnly ? baseLocale : undefined}><shown.document /></Prose>
			{/if}

			{#if previous !== undefined || next !== undefined}
				<nav
					aria-label={m.docs_pages_label()}
					class="mt-12 flex flex-wrap justify-between gap-4 border-t border-hairline pt-4 text-sm"
				>
					{#if previous}
						<a class="grid gap-1 link-quiet" href={siteHref(previous.path)}>
							<span class="text-xs tracking-widest text-fg-muted uppercase">{m.docs_previous()}</span>
							{previous.title()}
						</a>
					{:else}<span></span>{/if}
					{#if next}
						<a class="grid gap-1 text-right link-quiet" href={siteHref(next.path)}>
							<span class="text-xs tracking-widest text-fg-muted uppercase">{m.docs_next()}</span>
							{next.title()}
						</a>
					{/if}
				</nav>
			{/if}
		</main>
	</div>

	<SiteFooter />
</div>
