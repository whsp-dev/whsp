<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import { resolve } from '$app/paths';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import type { Snippet } from 'svelte';
	import Cursor from '$lib/components/app/Cursor.svelte';
	import CodeBlock from '$lib/components/site/CodeBlock.svelte';
	import GetStarted from '$lib/components/site/GetStarted.svelte';
	import NavLink from '$lib/components/site/NavLink.svelte';
	import PageHead from '$lib/components/site/PageHead.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import SealDemo from '$lib/components/site/SealDemo.svelte';
	import Section from '$lib/components/site/Section.svelte';
	import SiteFooter from '$lib/components/site/SiteFooter.svelte';
	import SiteHeader from '$lib/components/site/SiteHeader.svelte';
	import Tag from '$lib/components/site/Tag.svelte';
	import { Button } from '$lib/components/ui/button';
	import { m } from '$lib/paraglide/messages';
	import type { Platform } from '$lib/site/platform';
	import { LICENCE, REPO } from '$lib/site/project';

	// whsp.dev (PLAN.md W3), after design/landing/IDEAS.md: what whsp does, proved by the hero sealing a real message, then where
	// it runs, how to start on this machine, the keys, ntfy compared with sources, and the source. Still open with the owner: the
	// headline wording, the licence and the repository URL (placeholders, marked as such on the page).
	const appHref = resolve('/app');

	// The hero's second button: Install the CLI, or How to start where there is no CLI (Windows, phones).
	let hasCli = $state(true);
	function onPlatform(platform: Platform) {
		hasCli = platform !== 'windows' && platform !== 'phone';
	}

	// Checked against docs.ntfy.sh on 2026-12-05 (design/landing/IDEAS.md). `source` numbers the list under the table.
	interface Row {
		id: string;
		label: () => string;
		whsp: () => string;
		whspAhead: boolean;
		ntfy: () => string;
		ntfyAhead: boolean;
		source?: number;
		pending?: boolean;
	}
	const rows: Row[] = [
		{
			id: 'e2ee',
			label: m.site_compare_e2ee_label,
			whsp: m.site_compare_e2ee_whsp,
			whspAhead: true,
			ntfy: m.site_compare_e2ee_ntfy,
			ntfyAhead: false,
			source: 1
		},
		{
			id: 'hosted',
			label: m.site_compare_hosted_label,
			whsp: m.site_compare_hosted_whsp,
			whspAhead: true,
			ntfy: () => m.site_compare_hosted_ntfy({ domain: 'ntfy.sh' }),
			ntfyAhead: false,
			source: 2
		},
		{
			id: 'send-only',
			label: m.site_compare_send_only_label,
			whsp: m.site_compare_send_only_whsp,
			whspAhead: true,
			ntfy: m.site_compare_send_only_ntfy,
			ntfyAhead: false,
			source: 3
		},
		{
			id: 'access',
			label: m.site_compare_access_label,
			whsp: m.site_compare_access_whsp,
			whspAhead: true,
			ntfy: m.site_compare_access_ntfy,
			ntfyAhead: false,
			source: 4
		},
		{
			id: 'retention',
			label: m.site_compare_retention_label,
			whsp: m.site_compare_retention_whsp,
			whspAhead: true,
			ntfy: m.site_compare_retention_ntfy,
			ntfyAhead: false,
			source: 5
		},
		{
			id: 'self-host',
			label: m.site_compare_self_host_label,
			whsp: () => m.site_compare_self_host_whsp({ domain: 'whsp.dev' }),
			whspAhead: true,
			ntfy: m.site_compare_self_host_ntfy,
			ntfyAhead: true,
			source: 6
		},
		{
			id: 'phone',
			label: m.site_compare_phone_label,
			whsp: m.site_compare_phone_whsp,
			whspAhead: false,
			ntfy: m.site_compare_phone_ntfy,
			ntfyAhead: true
		}
	];

	const selfHost = `# build whsp-server from the repo, then
WHSP_ALLOW_SIGNUP=false whsp-server --port 8080

# point the CLI at it
whsp login --server https://whsp.example.com`;

	// The app's content width.
	const wrap = 'mx-auto w-full max-w-5xl px-4';
	const cardText = 'font-sans text-sm leading-relaxed text-fg-muted';
</script>

<PageHead title={m.site_title()} description={m.site_description()} />

<!-- A command in running text. -->
{#snippet code({ children }: Markup)}<code class="font-mono text-fg">
		{@render children?.()}
	</code>{/snippet}

<!-- A card of Where it runs: a status tag, a title and a line of text (a message, or a snippet when it holds a command). -->
{#snippet runCard(status: string, now: boolean, title: string, text: string | Snippet)}
	<li
		class={[
			'flex flex-col gap-2 border-hairline p-4 not-last:border-b sm:p-5 sm:not-last:border-b-0 sm:odd:border-r sm:nth-[-n+2]:border-b lg:not-last:border-r lg:nth-[-n+2]:border-b-0',
			now ? 'bg-surface' : 'border-dashed'
		]}
	>
		<span><Tag tone={now ? 'now' : 'planned'}>{status}</Tag></span>
		<h3 class="text-base font-semibold">{title}</h3>
		<p class={cardText}>
			{#if typeof text === 'string'}{text}{:else}{@render text()}{/if}
		</p>
	</li>
{/snippet}

<!-- A card of the keys: a title with the key's prefix when it has one, and a line of text. -->
{#snippet keyCard(title: string, prefix: string | null, text: string | Snippet)}
	<li
		class="grid gap-2 border-dashed border-hairline p-4 not-last:border-b sm:p-5 md:odd:border-r md:odd:border-solid md:nth-[-n+2]:border-b md:nth-last-[-n+2]:border-b-0"
	>
		<h3 class="text-base font-semibold">
			{title}
			{#if prefix !== null}<code class="font-medium text-phosphor">{prefix}</code>{/if}
		</h3>
		<p class={cardText}>
			{#if typeof text === 'string'}{text}{:else}{@render text()}{/if}
		</p>
	</li>
{/snippet}

<div class="relative flex min-h-dvh flex-col overflow-x-clip">
	<!-- The app's faint dot grid behind the hero, fading out down the page. -->
	<div
		class="pointer-events-none absolute inset-x-0 top-0 -z-10 h-[32rem] bg-dot-grid [mask-image:linear-gradient(to_bottom,black,transparent)]"
		aria-hidden="true"
	></div>
	<SiteHeader logoHref="#top">
		{#snippet nav()}
			<NavLink class="hidden md:inline" href="#how">{m.site_nav_how()}</NavLink>
			<NavLink class="hidden md:inline" href="#start">{m.site_nav_start()}</NavLink>
			<NavLink class="hidden md:inline" href="#compare">{m.site_nav_compare()}</NavLink>
			<NavLink href={REPO}>{m.site_nav_github()}</NavLink>
		{/snippet}
	</SiteHeader>

	<main id="top" class="flex-1">
		<div class={['py-10 sm:py-14', wrap]}>
			<div class="grid items-end gap-6 lg:grid-cols-2 lg:gap-10">
				<!-- The headline wording is still open (IDEAS.md, decision 3). -->
				<h1
					class="max-w-[14ch] text-[clamp(2.125rem,5vw,3.5rem)] leading-[1.05] font-semibold tracking-tight text-balance"
				>
					<!-- The last word keeps the cursor with it, so the cursor never wraps onto a line of its own. -->
					<ParaglideMessage message={m.site_hero_heading} inputs={{}}>
						{#snippet last({ children }: Markup)}<span class="whitespace-nowrap">
								{@render children?.()}<Cursor gap />
							</span>{/snippet}
					</ParaglideMessage>
				</h1>
				<div class="grid gap-6">
					<p class="max-w-prose font-sans text-base leading-relaxed text-fg-muted sm:text-lg">
						<ParaglideMessage message={m.site_hero_lead} inputs={{ command: 'whsp pub "backup finished"' }} {code} />
					</p>
					<div class="flex flex-wrap items-center gap-3">
						<Button href={appHref} size="lg">{m.site_hero_open_app()}</Button>
						<Button href="#start" variant="outline" size="lg">
							{hasCli ? m.site_hero_install() : m.site_hero_how_to_start()}
						</Button>
					</div>
					<p class="text-xs text-fg-muted">
						<ParaglideMessage message={m.site_hero_oss} inputs={{ repo: 'whsp-dev/whsp', licence: LICENCE }}>
							{#snippet repo({ children }: Markup)}<RepoLink>{@render children?.()}</RepoLink>{/snippet}
						</ParaglideMessage>
					</p>
				</div>
			</div>

			<div class="mt-10">
				<SealDemo />
			</div>
		</div>

		<Section id="runs" title={m.site_runs_title()} intro={m.site_runs_intro()}>
			<ul class="grid border border-hairline sm:grid-cols-2 lg:grid-cols-4">
				{@render runCard(m.site_runs_status_today(), true, m.site_runs_web_title(), m.site_runs_web_text())}
				{#snippet serverText()}
					<ParaglideMessage message={m.site_runs_server_text} inputs={{ command: 'whsp pub' }} {code} />
				{/snippet}
				{@render runCard(m.site_runs_status_cli(), true, m.site_runs_server_title(), serverText)}
				{#snippet desktopText()}
					<ParaglideMessage
						message={m.site_runs_desktop_text}
						inputs={{ login: 'whsp login', subscribe: 'whsp sub' }}
						{code}
					/>
				{/snippet}
				{@render runCard(m.site_runs_status_cli(), true, m.site_runs_desktop_title(), desktopText)}
				{@render runCard(m.site_runs_status_soon(), false, m.site_runs_phone_title(), m.site_runs_phone_text())}
			</ul>
		</Section>

		<GetStarted {onPlatform} />

		<Section id="keys" title={m.site_keys_title()} intro={m.site_keys_intro()}>
			<ul class="grid border border-hairline bg-surface md:grid-cols-2">
				{@render keyCard(m.site_keys_publish_title(), 'whsp_pub_…', m.site_keys_publish_text())}
				{#snippet approvalText()}
					<ParaglideMessage message={m.site_keys_approval_text} inputs={{ command: 'whsp login' }} {code} />
				{/snippet}
				{@render keyCard(m.site_keys_approval_title(), null, approvalText)}
				{@render keyCard(m.site_keys_recovery_title(), 'whsp_rec_…', m.site_keys_recovery_text())}
				{@render keyCard(m.site_keys_memory_title(), null, m.site_keys_memory_text())}
			</ul>
		</Section>

		<Section id="compare" title={m.site_compare_title()} intro={m.site_compare_intro()}>
			<table class="w-full border border-hairline bg-surface text-left font-sans text-sm leading-relaxed">
				<thead class="hidden sm:table-header-group">
					<tr class="border-b border-dashed border-hairline font-mono text-xs tracking-widest text-fg-muted uppercase">
						<td class="px-4 py-2"></td>
						<th scope="col" class="px-4 py-2 font-normal">whsp</th>
						<th scope="col" class="px-4 py-2 font-normal">ntfy</th>
					</tr>
				</thead>
				<tbody>
					{#each rows as row (row.id)}
						<tr class="grid gap-1 border-b border-dashed border-hairline p-4 last:border-b-0 sm:table-row sm:p-0">
							<th scope="row" class="align-top font-mono text-sm font-medium sm:w-[24%] sm:px-4 sm:py-3">
								{row.label()}
							</th>
							<td class={['align-top sm:px-4 sm:py-3', row.whspAhead ? 'text-fg' : 'text-fg-muted']}>
								<span class="mr-2 inline-block w-[5ch] font-mono text-xs text-phosphor sm:hidden">
									whsp
								</span>{row.whsp()}
								{#if row.pending === true}<Tag tone="planned" class="ml-1">{m.site_compare_pending()}</Tag>{/if}
							</td>
							<td class={['align-top sm:px-4 sm:py-3', row.ntfyAhead ? 'text-fg' : 'text-fg-muted']}>
								<span class="mr-2 inline-block w-[5ch] font-mono text-xs text-phosphor sm:hidden">
									ntfy
								</span>{row.ntfy()}{#if row.source !== undefined}<sup>
										<a
											class="ml-0.5 font-mono text-phosphor no-underline hover:underline"
											href="#source-{row.source}"
											aria-label={m.site_compare_source_label({ number: row.source })}
										>
											{row.source}
										</a>
									</sup>{/if}
							</td>
						</tr>
					{/each}
				</tbody>
			</table>
			<ol class="mt-3 list-decimal pl-5 font-sans text-xs text-fg-muted">
				<li id="source-1">
					<a
						class="inline-block py-1 link-quiet"
						href="https://docs.ntfy.sh/faq/#will-you-know-what-topics-exist-can-you-spy-on-me"
					>
						{m.site_compare_source_1()}
					</a>
				</li>
				<li id="source-2">
					<a class="inline-block py-1 link-quiet" href="https://docs.ntfy.sh/faq/#is-firebase-used">
						{m.site_compare_source_2()}
					</a>
				</li>
				<li id="source-3">
					<ParaglideMessage message={m.site_compare_source_3} inputs={{}}>
						{#snippet acl({ children }: Markup)}<a
								class="inline-block py-1 link-quiet"
								href="https://docs.ntfy.sh/config/#access-control-list-acl"
							>
								{@render children?.()}
							</a>{/snippet}
						{#snippet tokens({ children }: Markup)}<a
								class="inline-block py-1 link-quiet"
								href="https://docs.ntfy.sh/config/#access-tokens"
							>
								{@render children?.()}
							</a>{/snippet}
					</ParaglideMessage>
				</li>
				<li id="source-4">
					<ParaglideMessage message={m.site_compare_source_4} inputs={{}}>
						{#snippet access({ children }: Markup)}<a
								class="inline-block py-1 link-quiet"
								href="https://docs.ntfy.sh/config/#access-control"
							>
								{@render children?.()}
							</a>{/snippet}
						{#snippet topic({ children }: Markup)}<a
								class="inline-block py-1 link-quiet"
								href="https://docs.ntfy.sh/publish/#picking-a-topic"
							>
								{@render children?.()}
							</a>{/snippet}
					</ParaglideMessage>
				</li>
				<li id="source-5">
					<a class="inline-block py-1 link-quiet" href="https://docs.ntfy.sh/config/#message-cache">
						{m.site_compare_source_5()}
					</a>
				</li>
				<li id="source-6">
					<a class="inline-block py-1 link-quiet" href="https://docs.ntfy.sh/faq/#can-i-self-host-it">
						{m.site_compare_source_6()}
					</a>
				</li>
			</ol>
		</Section>

		<Section id="oss" title={m.site_oss_title()} class="grid items-start gap-6 lg:grid-cols-2 lg:gap-10">
			<div class="grid gap-3">
				<p class="max-w-prose font-sans text-sm leading-relaxed text-fg-muted">
					{m.site_oss_source_text()}
				</p>
				<p class="max-w-prose font-sans text-sm leading-relaxed text-fg-muted">
					{m.site_oss_self_host_text({ domain: 'whsp.dev' })}
				</p>
				<div class="mt-3 flex flex-wrap items-center gap-3">
					<Button href={REPO} variant="outline" translate="no">github.com/whsp-dev/whsp</Button>
					<Tag tone="planned">{m.site_oss_placeholder()}</Tag>
					<Tag>{LICENCE}</Tag>
				</div>
			</div>
			<CodeBlock code={selfHost} label={m.site_oss_copy()} />
		</Section>
	</main>

	<SiteFooter />
</div>
