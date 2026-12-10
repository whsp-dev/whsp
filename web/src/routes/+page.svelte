<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import { resolve } from '$app/paths';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import type { Snippet } from 'svelte';
	import Cursor from '$lib/components/app/Cursor.svelte';
	import CodeBlock from '$lib/components/site/CodeBlock.svelte';
	import GetStarted from '$lib/components/site/GetStarted.svelte';
	import GithubMark from '$lib/components/site/GithubMark.svelte';
	import NavLink from '$lib/components/site/NavLink.svelte';
	import PageHead from '$lib/components/site/PageHead.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import RepoNavLink from '$lib/components/site/RepoNavLink.svelte';
	import SealDemo from '$lib/components/site/SealDemo.svelte';
	import Section from '$lib/components/site/Section.svelte';
	import SiteFooter from '$lib/components/site/SiteFooter.svelte';
	import SiteHeader from '$lib/components/site/SiteHeader.svelte';
	import StoreLinks from '$lib/components/site/StoreLinks.svelte';
	import Tag from '$lib/components/site/Tag.svelte';
	import { Button } from '$lib/components/ui/button';
	import { m } from '$lib/paraglide/messages';
	import type { Platform } from '$lib/site/platform';
	import { FREE, PRO, formatCount, formatEuros, type Plan } from '$lib/site/plans';
	import { LICENCE, LICENCE_URL, REPO } from '$lib/site/project';

	// whsp.dev (PLAN.md W3), after design/landing/IDEAS.md: what whsp does, proved by the hero sealing a real message, then where
	// it runs, how to start on this machine, the keys, the plans, and the source. No comparison with other services (IDEAS.md, decision 6).
	// Still open with the owner: the headline wording (IDEAS.md, decision 3).
	const appHref = resolve('/app');

	// The hero's second button: Install the CLI, or How to start where there is no CLI (Windows, phones).
	let hasCli = $state(true);
	function onPlatform(platform: Platform) {
		hasCli = platform !== 'windows' && platform !== 'phone';
	}

	const selfHost = `# build whsp-server from the repo, then
WHSP_ALLOW_SIGNUP=false whsp-server --port 8080

# point the CLI at it
whsp login --server https://whsp.example.com`;

	// The app's content width.
	const wrap = 'mx-auto w-full max-w-5xl px-4';
	const cardText = 'font-sans text-sm leading-relaxed text-fg-muted';
</script>

<PageHead title={m.site_title()} description={m.site_description()} />

<!-- The licence's name in running text, linking to LICENSE. -->
<!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- LICENCE_URL is an outside URL, which resolve() doesn't apply to. -->
{#snippet licence({ children }: Markup)}<a class="link-quiet" href={LICENCE_URL} translate="no">
		{@render children?.()}
	</a>{/snippet}

<!-- A command in running text. -->
{#snippet code({ children }: Markup)}<code class="font-mono text-fg">
		{@render children?.()}
	</code>{/snippet}

<!-- A card of Where it runs: a tag for what kind of thing it is, a title and a line of text (a message, or a snippet when it holds a command). -->
{#snippet runCard(kind: string, title: string, text: string | Snippet, more?: Snippet)}
	<li
		class="flex flex-col gap-2 border-hairline bg-surface p-4 not-last:border-b sm:p-5 sm:not-last:border-b-0 sm:odd:border-r sm:nth-[-n+2]:border-b lg:not-last:border-r lg:nth-[-n+2]:border-b-0"
	>
		<span><Tag tone="now">{kind}</Tag></span>
		<h3 class="text-base font-semibold">{title}</h3>
		<p class={cardText}>
			{#if typeof text === 'string'}{text}{:else}{@render text()}{/if}
		</p>
		{@render more?.()}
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

<!-- A plan's price: the amount large, the rest of the line as meta. -->
{#snippet amount({ children }: Markup)}<span class="text-2xl font-semibold text-fg">
		{@render children?.()}
	</span>{/snippet}

<!-- A card of Pricing: a status tag, a title, the price line, the limits when the plan has them, a line of text and an optional
link. Coming soon is drawn dashed, as in Where it runs. -->
{#snippet planCard(
	status: string,
	now: boolean,
	title: string,
	price: Snippet,
	plan: Plan | null,
	text: Snippet,
	link: Snippet | null
)}
	<li
		class={[
			'flex flex-col gap-3 border-hairline p-4 not-last:border-b sm:p-5 lg:not-last:border-r lg:not-last:border-b-0',
			now ? 'bg-surface' : 'border-dashed'
		]}
	>
		<span><Tag tone={now ? 'now' : 'planned'}>{status}</Tag></span>
		<h3 class="text-base font-semibold">{title}</h3>
		<p class="font-mono text-xs text-fg-muted">{@render price()}</p>
		{#if plan !== null}
			<dl
				aria-label={m.site_plans_limits_label()}
				class="grid grid-cols-[1fr_auto] gap-x-4 border-y border-dashed border-hairline py-3 font-mono text-xs leading-6"
			>
				<dt class="text-fg-muted">{m.site_plans_topics()}</dt>
				<dd class="text-right text-fg tabular-nums">{formatCount(plan.topics)}</dd>
				<dt class="text-fg-muted">{m.site_plans_messages()}</dt>
				<dd class="text-right text-fg tabular-nums">{formatCount(plan.messagesPerDay)}</dd>
				<dt class="text-fg-muted">{m.site_plans_kept()}</dt>
				<dd class="text-right text-fg tabular-nums">
					{plan.keptHours % 24 === 0 && plan.keptHours > 24
						? m.site_plans_days({ count: plan.keptHours / 24 })
						: m.site_plans_hours({ count: plan.keptHours })}
				</dd>
				<dt class="text-fg-muted">{m.site_plans_devices()}</dt>
				<dd class="text-right text-fg tabular-nums">{formatCount(plan.devices)}</dd>
			</dl>
		{/if}
		<p class={cardText}>{@render text()}</p>
		{#if link !== null}<p class="mt-auto font-mono text-sm">{@render link()}</p>{/if}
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
			<NavLink class="hidden md:inline" href="#pricing">{m.site_nav_pricing()}</NavLink>
			<RepoNavLink>{m.site_nav_github()}</RepoNavLink>
		{/snippet}
	</SiteHeader>

	<main id="top" class="flex-1">
		<div class={['py-10 sm:py-14', wrap]}>
			<div class="grid items-end gap-6 lg:grid-cols-[1.15fr_1fr] lg:gap-10">
				<h1
					class="max-w-[19ch] min-w-0 text-[clamp(1.875rem,3.6vw,3.5rem)] leading-[1.05] font-semibold tracking-tight text-balance wrap-break-word hyphens-auto"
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
						<ParaglideMessage
							message={m.site_hero_source}
							inputs={{ repo: 'whsp-dev/whsp', licence: LICENCE }}
							{licence}
						>
							{#snippet repo({ children }: Markup)}<RepoLink>{@render children?.()}</RepoLink>{/snippet}
						</ParaglideMessage>
					</p>
				</div>
			</div>

			<div class="mt-10">
				<SealDemo />
			</div>
		</div>

		<!-- The two kinds of topic (design/webhooks.md), as equals: the demo above is the sealed one. -->
		<Section id="ways" title={m.site_ways_title()} intro={m.site_ways_intro()}>
			<ul class="grid border border-hairline bg-surface md:grid-cols-2">
				{#snippet sealedText()}
					<ParaglideMessage message={m.site_ways_sealed_text} inputs={{ command: 'whsp pub' }} {code} />
				{/snippet}
				{@render keyCard(m.site_ways_sealed_title(), 'whsp pub', sealedText)}
				{@render keyCard(m.site_ways_webhook_title(), '/v1/hook/…', m.site_ways_webhook_text())}
			</ul>
		</Section>

		<Section id="runs" title={m.site_runs_title()} intro={m.site_runs_intro()}>
			<ul class="grid border border-hairline sm:grid-cols-2 lg:grid-cols-4">
				{#snippet stores()}<StoreLinks short class="mt-1" />{/snippet}
				{@render runCard(m.site_runs_kind_app(), m.site_runs_phone_title(), m.site_runs_phone_text(), stores)}
				{@render runCard(m.site_runs_kind_browser(), m.site_runs_web_title(), m.site_runs_web_text())}
				{#snippet desktopText()}
					<ParaglideMessage
						message={m.site_runs_desktop_text}
						inputs={{ login: 'whsp login', subscribe: 'whsp sub' }}
						{code}
					/>
				{/snippet}
				{@render runCard(m.site_runs_kind_cli(), m.site_runs_desktop_title(), desktopText)}
				{#snippet serverText()}
					<ParaglideMessage
						message={m.site_runs_server_text}
						inputs={{ command: 'whsp pub', bridge: 'whsp bridge' }}
						{code}
					/>
				{/snippet}
				{@render runCard(m.site_runs_kind_cli(), m.site_runs_server_title(), serverText)}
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

		<Section id="pricing" title={m.site_plans_title()} intro={m.site_plans_intro()}>
			<ul class="grid border border-hairline lg:grid-cols-3">
				{#snippet freePrice()}
					<ParaglideMessage message={m.site_plans_free_price} inputs={{ price: formatEuros(FREE.price) }} {amount} />
				{/snippet}
				{#snippet freeText()}{m.site_plans_free_text({ domain: 'whsp.dev' })}{/snippet}
				{@render planCard(
					m.site_plans_status_available(),
					true,
					m.site_plans_free_title(),
					freePrice,
					FREE,
					freeText,
					null
				)}
				{#snippet proPrice()}
					<ParaglideMessage
						message={m.site_plans_pro_price}
						inputs={{ price: formatEuros(PRO.price), yearly: formatEuros(PRO.priceYearly) }}
						{amount}
					/>
				{/snippet}
				{#snippet proText()}{m.site_plans_pro_text()}{/snippet}
				{#snippet proLink()}<a class="link-quiet" href={resolve('/app/account')}>{m.site_plans_pro_link()}</a>{/snippet}
				{@render planCard(
					m.site_plans_status_available(),
					true,
					m.site_plans_pro_title(),
					proPrice,
					PRO,
					proText,
					proLink
				)}
				{#snippet selfPrice()}
					<ParaglideMessage message={m.site_plans_self_price} inputs={{}} {amount} />
				{/snippet}
				{#snippet selfText()}
					<ParaglideMessage
						message={m.site_plans_self_text}
						inputs={{ server: 'whsp-server', domain: 'whsp.dev' }}
						{code}
					/>
				{/snippet}
				{#snippet selfLink()}<a class="link-quiet" href="#source">{m.site_plans_self_link()}</a>{/snippet}
				{@render planCard(
					m.site_plans_status_available(),
					true,
					m.site_plans_self_title(),
					selfPrice,
					null,
					selfText,
					selfLink
				)}
			</ul>
		</Section>

		<Section id="source" title={m.site_source_title()} class="grid items-start gap-6 lg:grid-cols-2 lg:gap-10">
			<div class="grid gap-3">
				<p class="max-w-prose font-sans text-sm leading-relaxed text-fg-muted">
					{m.site_source_text()}
				</p>
				<p class="max-w-prose font-sans text-sm leading-relaxed text-fg-muted">
					<ParaglideMessage
						message={m.site_source_licence}
						inputs={{ licence: LICENCE, domain: 'whsp.dev' }}
						{licence}
					/>
				</p>
				<p class="max-w-prose font-sans text-sm leading-relaxed text-fg-muted">
					{m.site_source_self_host_text({ domain: 'whsp.dev' })}
				</p>
				<div class="mt-3">
					<Button href={REPO} variant="outline" translate="no"><GithubMark />github.com/whsp-dev/whsp</Button>
				</div>
			</div>
			<CodeBlock code={selfHost} label={m.site_source_copy()} />
		</Section>
	</main>

	<SiteFooter />
</div>
