<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import CodeBlock from '$lib/components/site/CodeBlock.svelte';
	import NavLink from '$lib/components/site/NavLink.svelte';
	import PageHead from '$lib/components/site/PageHead.svelte';
	import RepoNavLink from '$lib/components/site/RepoNavLink.svelte';
	import Section from '$lib/components/site/Section.svelte';
	import SiteFooter from '$lib/components/site/SiteFooter.svelte';
	import SiteHeader from '$lib/components/site/SiteHeader.svelte';
	import StoreLinks from '$lib/components/site/StoreLinks.svelte';
	import { m } from '$lib/paraglide/messages';
	import { siteHref } from '$lib/site/href';
	import {
		APT_UPGRADE,
		AUR_SOURCE,
		AUR_UPGRADE,
		AUR_BINARY,
		BREW_UPGRADE,
		DNF_UPGRADE,
		LATEST_RELEASE,
		LINUX_ARCHIVE_INSTALL,
		MAC_ARCHIVE_INSTALL
	} from '$lib/site/project';

	// Where every "update whsp" leads (design/force-update.md, The /update page): a server's refusal names this address, so even a
	// client from before forced updates, which shows only that, finds each platform's way to update here. The CLI's commands are
	// the ones its own line names for how it was installed.
</script>

<PageHead title={m.page_title({ page: m.update_title() })} description={m.update_description()} />

<!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- the release is an outside URL, which resolve() doesn't apply to. -->
{#snippet releaseLink({ children }: Markup)}<a class="link-quiet" href={LATEST_RELEASE}>
		{@render children?.()}
	</a>{/snippet}
{#snippet inlineCode({ children }: Markup)}<code class="font-mono text-fg" translate="no">
		{@render children?.()}
	</code>{/snippet}

{#snippet way(title: string, code: string, label: string)}
	<div class="grid gap-2">
		<h3 class="text-base font-semibold">{title}</h3>
		<CodeBlock {code} {label} />
	</div>
{/snippet}

<div class="flex min-h-dvh flex-col">
	<SiteHeader logoHref={siteHref('/')}>
		{#snippet nav()}
			<NavLink class="hidden sm:inline" href={siteHref('/privacy')}>{m.legal_nav_privacy()}</NavLink>
			<NavLink class="hidden sm:inline" href={siteHref('/terms')}>{m.legal_nav_terms()}</NavLink>
			<RepoNavLink>{m.legal_nav_github()}</RepoNavLink>
		{/snippet}
	</SiteHeader>

	<main class="flex-1">
		<div class="mx-auto w-full max-w-5xl px-4 py-10 sm:py-14">
			<h1 class="text-[clamp(1.5rem,5vw,3rem)] leading-[1.1] font-semibold tracking-tight wrap-break-word hyphens-auto">
				{m.update_title()}
			</h1>
			<p class="mt-4 max-w-prose font-sans text-base leading-relaxed text-fg-muted">{m.update_intro()}</p>
			<p class="mt-3 max-w-prose font-sans text-sm leading-relaxed text-fg-muted">{m.update_kept()}</p>
		</div>

		<Section id="apps" title={m.update_apps_title()} intro={m.update_apps_intro()} class="grid gap-4">
			<StoreLinks />
			<p class="max-w-prose font-sans text-sm leading-relaxed text-fg-muted">
				<ParaglideMessage message={m.update_apk_text} inputs={{}} link={releaseLink} />
			</p>
		</Section>

		<Section id="cli" title={m.update_cli_title()} intro={m.update_cli_intro()} class="grid gap-6">
			{@render way(m.update_cli_brew(), BREW_UPGRADE, m.update_cli_brew_copy())}
			{@render way(m.site_start_distro_debian(), APT_UPGRADE, m.update_cli_apt_copy())}
			{@render way(m.site_start_distro_fedora(), DNF_UPGRADE, m.update_cli_dnf_copy())}
			<div class="grid gap-2">
				<h3 class="text-base font-semibold">{m.site_start_distro_arch()}</h3>
				<p class="font-sans text-sm leading-relaxed text-fg-muted">
					<ParaglideMessage
						message={m.update_cli_aur_text}
						inputs={{ binary: AUR_BINARY, source: AUR_SOURCE }}
						code={inlineCode}
					/>
				</p>
				<CodeBlock code={AUR_UPGRADE} label={m.update_cli_aur_copy()} />
			</div>
			<div class="grid gap-2">
				<h3 class="text-base font-semibold">{m.update_cli_archive()}</h3>
				<p class="font-sans text-sm leading-relaxed text-fg-muted">{m.update_cli_archive_text()}</p>
				<p class="mt-2 text-xs text-fg-muted">{m.site_start_tab_macos()}</p>
				<CodeBlock code={MAC_ARCHIVE_INSTALL} label={m.site_start_mac_copy()} />
				<p class="mt-2 text-xs text-fg-muted">{m.site_start_tab_linux()}</p>
				<CodeBlock code={LINUX_ARCHIVE_INSTALL} label={m.site_start_linux_copy()} />
			</div>
		</Section>

		<Section id="web" title={m.update_web_title()}>
			<p class="max-w-prose font-sans text-sm leading-relaxed text-fg-muted">{m.update_web_text()}</p>
		</Section>
	</main>

	<SiteFooter />
</div>
