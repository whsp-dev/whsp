<script lang="ts">
	import { resolve } from '$app/paths';
	import Cursor from '$lib/components/app/Cursor.svelte';
	import Logo from '$lib/components/app/Logo.svelte';
	import ThemeToggle from '$lib/components/app/ThemeToggle.svelte';
	import CodeBlock from '$lib/components/site/CodeBlock.svelte';
	import GetStarted from '$lib/components/site/GetStarted.svelte';
	import SealDemo from '$lib/components/site/SealDemo.svelte';
	import Section from '$lib/components/site/Section.svelte';
	import Tag from '$lib/components/site/Tag.svelte';
	import { Button } from '$lib/components/ui/button';
	import type { Platform } from '$lib/site/platform';

	// whsp.dev (PLAN.md W3), after design/landing/IDEAS.md: what whsp does, proved by the hero sealing a real message, then where
	// it runs, how to start on this machine, the keys, ntfy compared with sources, and the source. Still open with the owner: the
	// headline wording, the licence and the repository URL (placeholders, marked as such on the page).
	const REPO = 'https://github.com/whsp-dev/whsp';
	const LICENCE = 'LICENCE-TBD';
	const appHref = resolve('/app');

	let installLabel = $state('Install the CLI');
	function onPlatform(platform: Platform) {
		installLabel = platform === 'windows' || platform === 'phone' ? 'How to start' : 'Install the CLI';
	}

	const runs = [
		{
			status: 'works today',
			now: true,
			title: 'Web app',
			text: 'Sign up, keep your recovery key, manage topics and read them in any modern browser. It also approves CLI sign-ins.'
		},
		{
			status: 'CLI',
			now: true,
			title: 'On a server',
			text: 'Cron, CI, a NAS, Home Assistant. Give it one topic’s publish key and `whsp pub`: it can send, never read.'
		},
		{
			status: 'CLI',
			now: true,
			title: 'On your desktop',
			text: '`whsp login` signs in through your browser; `whsp sub` streams every topic to your terminal.'
		},
		{
			status: 'coming soon',
			now: false,
			title: 'On your phone',
			text: 'Android and iOS apps are on the way. Until then, the web app works in your phone’s browser.'
		}
	] as const;

	const keys = [
		{
			title: 'Publish keys',
			code: 'whsp_pub_…',
			text: 'For machines. A key sends to one topic and nothing else: it can’t read past or future messages or touch your account. Remove the topic and the key stops working everywhere.'
		},
		{
			title: 'Sign in by approval',
			code: null,
			text: '`whsp login` prints a link; your signed-in browser approves it and seals the session to the CLI. No password typed in a terminal.'
		},
		{
			title: 'Recovery key',
			code: 'whsp_rec_…',
			text: 'Shown once at sign-up. Forget your password and you lose nothing; the server still can’t open your topics.'
		},
		{
			title: 'Nothing left in the browser',
			code: null,
			text: 'The web app keeps its keys in the tab’s memory only. Close it and nothing on disk opens your topics.'
		}
	] as const;

	// Checked against docs.ntfy.sh on 2026-12-05 (design/landing/IDEAS.md). `source` numbers the list under the table.
	interface Row {
		label: string;
		whsp: string;
		whspAhead: boolean;
		ntfy: string;
		ntfyAhead: boolean;
		source?: number;
		pending?: boolean;
	}
	const rows: Row[] = [
		{
			label: 'End-to-end encryption',
			whsp: 'Every message, sealed on the sender',
			whspAhead: true,
			ntfy: 'Not offered; the docs suggest running your own server if you don’t trust the operator',
			ntfyAhead: false,
			source: 1
		},
		{
			label: 'What a hosted server sees',
			whsp: 'Topic ids, sizes and times',
			whspAhead: true,
			ntfy: 'Messages and topic names; on ntfy.sh, messages also go through Firebase',
			ntfyAhead: false,
			source: 2
		},
		{
			label: 'Send-only access',
			whsp: 'A publish key that can’t decrypt, even if the server is breached',
			whspAhead: true,
			ntfy: 'Write-only access rules the server enforces; access tokens cover the whole account',
			ntfyAhead: false,
			source: 3
		},
		{
			label: 'Who can use a topic',
			whsp: 'Every topic belongs to an account',
			whspAhead: true,
			ntfy: 'Open by default: the topic name acts as the password',
			ntfyAhead: false,
			source: 4
		},
		{
			// What main does today. The web-inbox work moves it to 3 days by default, 1 hour to 7 days: update this row, and drop
			// `pending`, when that lands.
			label: 'Messages kept for offline devices',
			whsp: '24 hours by default, 1 minute to 7 days',
			whspAhead: true,
			ntfy: '12 hours by default',
			ntfyAhead: false,
			source: 5,
			pending: true
		},
		{
			label: 'Self-hosting',
			whsp: 'Yes, the same binary as whsp.dev',
			whspAhead: true,
			ntfy: 'Yes',
			ntfyAhead: true,
			source: 6
		},
		{ label: 'Phone apps', whsp: 'Coming soon', whspAhead: false, ntfy: 'Android and iOS', ntfyAhead: true }
	];

	const selfHost = `# build whsp-server from the repo, then
WHSP_ALLOW_SIGNUP=false whsp-server --port 8080

# point the CLI at it
whsp login --server https://whsp.example.com`;

	// The app's content width, and its header's section links.
	const wrap = 'mx-auto w-full max-w-5xl px-4';
	const navLink =
		'border-b-2 border-transparent px-2 py-1 text-xs tracking-widest text-fg-muted uppercase hover:text-fg focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none sm:px-3';
	const cardText = 'font-sans text-sm leading-relaxed text-fg-muted';
</script>

<svelte:head>
	<title>whsp: push notifications the server can’t read</title>
	<meta
		name="description"
		content="End-to-end encrypted push notifications from your scripts and servers to your devices. The relay only ever sees ciphertext."
	/>
</svelte:head>

<!-- `code` in card text: the copy marks commands with backticks. -->
{#snippet prose(text: string)}
	{#each text.split('`') as piece, i (i)}{#if i % 2 === 1}<code class="font-mono text-fg">
				{piece}
			</code>{:else}{piece}{/if}{/each}
{/snippet}

<div class="relative flex min-h-dvh flex-col overflow-x-clip">
	<!-- The app's faint dot grid behind the hero, fading out down the page. -->
	<div
		class="pointer-events-none absolute inset-x-0 top-0 -z-10 h-[32rem] bg-dot-grid [mask-image:linear-gradient(to_bottom,black,transparent)]"
		aria-hidden="true"
	></div>
	<!-- The app's header: the mark, the links, then the buttons with the theme switch last. -->
	<header class="border-b border-hairline bg-canvas/80">
		<div class={['flex h-14 items-center justify-between gap-3', wrap]}>
			<Logo href="#top" />
			<nav aria-label="Sections" class="mr-auto ml-2 flex items-center sm:ml-6">
				<a class={['hidden md:inline', navLink]} href="#how">How it works</a>
				<a class={['hidden md:inline', navLink]} href="#start">Get started</a>
				<a class={['hidden md:inline', navLink]} href="#compare">Compare</a>
				<a class={navLink} href={REPO}>GitHub</a>
			</nav>
			<div class="flex min-w-0 items-center gap-3">
				<Button href={appHref} variant="outline" size="sm">Web app</Button>
				<ThemeToggle />
			</div>
		</div>
	</header>

	<main id="top" class="flex-1">
		<div class={['py-10 sm:py-14', wrap]}>
			<div class="grid items-end gap-6 lg:grid-cols-2 lg:gap-10">
				<!-- The headline wording is still open (IDEAS.md, decision 3). -->
				<h1
					class="max-w-[14ch] text-[clamp(2.125rem,5vw,3.5rem)] leading-[1.05] font-semibold tracking-tight text-balance"
				>
					<!-- The last word keeps the cursor with it, so the cursor never wraps onto a line of its own. -->
					Push notifications the server can’t <span class="whitespace-nowrap">read.<Cursor gap /></span>
				</h1>
				<div class="grid gap-6">
					<p class="max-w-prose font-sans text-base leading-relaxed text-fg-muted sm:text-lg">
						Send an alert from any script, server or CI job with one line:
						<code class="font-mono text-fg">whsp pub "backup finished"</code>. It’s sealed on your machine, the relay
						carries only ciphertext, and only your devices can open it.
					</p>
					<div class="flex flex-wrap items-center gap-3">
						<Button href={appHref} size="lg">Open the web app</Button>
						<Button href="#start" variant="outline" size="lg">{installLabel}</Button>
					</div>
					<p class="text-xs text-fg-muted">
						Free and open source · <a class="link-quiet" href={REPO}>whsp-dev/whsp</a> · {LICENCE}
					</p>
				</div>
			</div>

			<div class="mt-10">
				<SealDemo />
			</div>
		</div>

		<Section
			id="runs"
			title="Where it runs"
			intro="Send from the machines that do the work. Read on the devices you carry."
		>
			<ul class="grid border border-hairline sm:grid-cols-2 lg:grid-cols-4">
				{#each runs as card (card.title)}
					<li
						class={[
							'flex flex-col gap-2 border-hairline p-4 not-last:border-b sm:p-5 sm:not-last:border-b-0 sm:odd:border-r sm:nth-[-n+2]:border-b lg:not-last:border-r lg:nth-[-n+2]:border-b-0',
							card.now ? 'bg-surface' : 'border-dashed'
						]}
					>
						<span><Tag tone={card.now ? 'now' : 'planned'}>{card.status}</Tag></span>
						<h3 class="text-base font-semibold">{card.title}</h3>
						<p class={cardText}>{@render prose(card.text)}</p>
					</li>
				{/each}
			</ul>
		</Section>

		<GetStarted {onPlatform} />

		<Section
			id="keys"
			title="Keys that do one job each"
			intro="Accounts work like a password manager’s: keys are made on your device, and the server stores only what it can’t open."
		>
			<ul class="grid border border-hairline bg-surface md:grid-cols-2">
				{#each keys as key (key.title)}
					<li
						class="grid gap-2 border-dashed border-hairline p-4 not-last:border-b sm:p-5 md:odd:border-r md:odd:border-solid md:nth-[-n+2]:border-b md:nth-last-[-n+2]:border-b-0"
					>
						<h3 class="text-base font-semibold">
							{key.title}
							{#if key.code !== null}<code class="font-medium text-phosphor">{key.code}</code>{/if}
						</h3>
						<p class={cardText}>{@render prose(key.text)}</p>
					</li>
				{/each}
			</ul>
		</Section>

		<Section
			id="compare"
			title="Compared with ntfy"
			intro="ntfy is mature and popular, and whsp has the same shape: topics, and one line to publish. The difference is who can read your messages."
		>
			<table class="w-full border border-hairline bg-surface text-left font-sans text-sm leading-relaxed">
				<thead class="hidden sm:table-header-group">
					<tr class="border-b border-dashed border-hairline font-mono text-xs tracking-widest text-fg-muted uppercase">
						<td class="px-4 py-2"></td>
						<th scope="col" class="px-4 py-2 font-normal">whsp</th>
						<th scope="col" class="px-4 py-2 font-normal">ntfy</th>
					</tr>
				</thead>
				<tbody>
					{#each rows as row (row.label)}
						<tr class="grid gap-1 border-b border-dashed border-hairline p-4 last:border-b-0 sm:table-row sm:p-0">
							<th scope="row" class="align-top font-mono text-sm font-medium sm:w-[24%] sm:px-4 sm:py-3">
								{row.label}
							</th>
							<td class={['align-top sm:px-4 sm:py-3', row.whspAhead ? 'text-fg' : 'text-fg-muted']}>
								<span class="mr-2 inline-block w-[5ch] font-mono text-xs text-phosphor sm:hidden">whsp</span>{row.whsp}
								{#if row.pending === true}<Tag tone="planned" class="ml-1">pending</Tag>{/if}
							</td>
							<td class={['align-top sm:px-4 sm:py-3', row.ntfyAhead ? 'text-fg' : 'text-fg-muted']}>
								<span class="mr-2 inline-block w-[5ch] font-mono text-xs text-phosphor sm:hidden">
									ntfy
								</span>{row.ntfy}{#if row.source !== undefined}<sup>
										<a
											class="ml-0.5 font-mono text-phosphor no-underline hover:underline"
											href="#source-{row.source}"
											aria-label="Source {row.source}"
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
						ntfy FAQ: can you spy on me?
					</a>
				</li>
				<li id="source-2">
					<a class="inline-block py-1 link-quiet" href="https://docs.ntfy.sh/faq/#is-firebase-used">
						ntfy FAQ: is Firebase used?
					</a>
				</li>
				<li id="source-3">
					<a class="inline-block py-1 link-quiet" href="https://docs.ntfy.sh/config/#access-control-list-acl">
						ntfy config: access control list
					</a>,
					<a class="inline-block py-1 link-quiet" href="https://docs.ntfy.sh/config/#access-tokens">access tokens</a>
				</li>
				<li id="source-4">
					<a class="inline-block py-1 link-quiet" href="https://docs.ntfy.sh/config/#access-control">
						ntfy config: access control
					</a>,
					<a class="inline-block py-1 link-quiet" href="https://docs.ntfy.sh/publish/#picking-a-topic">
						picking a topic
					</a>
				</li>
				<li id="source-5">
					<a class="inline-block py-1 link-quiet" href="https://docs.ntfy.sh/config/#message-cache">
						ntfy config: message cache
					</a>
				</li>
				<li id="source-6">
					<a class="inline-block py-1 link-quiet" href="https://docs.ntfy.sh/faq/#can-i-self-host-it">
						ntfy FAQ: can I self-host it?
					</a>
				</li>
			</ol>
		</Section>

		<Section id="oss" title="Free and open source" class="grid items-start gap-6 lg:grid-cols-2 lg:gap-10">
			<div class="grid gap-3">
				<p class="max-w-prose font-sans text-sm leading-relaxed text-fg-muted">
					Read every line that touches your messages: the crypto, the relay, the CLI and this site live in one
					repository, and every client passes the same published test vectors.
				</p>
				<p class="max-w-prose font-sans text-sm leading-relaxed text-fg-muted">
					Run your own relay with the same binary that serves whsp.dev, and close sign-up once your account exists.
				</p>
				<div class="mt-3 flex flex-wrap items-center gap-3">
					<Button href={REPO} variant="outline">github.com/whsp-dev/whsp</Button>
					<Tag tone="planned">placeholder</Tag>
					<Tag>{LICENCE}</Tag>
				</div>
			</div>
			<CodeBlock code={selfHost} label="Copy the self-hosting commands" />
		</Section>
	</main>

	<footer class={['py-4 text-center text-xs text-fg-muted', wrap]}>
		End-to-end encrypted: the server never sees your messages or your keys.
	</footer>
</div>
