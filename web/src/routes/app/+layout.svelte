<script lang="ts">
	import LogOut from '@lucide/svelte/icons/log-out';
	import UserRound from '@lucide/svelte/icons/user-round';
	import { untrack } from 'svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import Logo from '$lib/components/app/Logo.svelte';
	import ThemeToggle from '$lib/components/app/ThemeToggle.svelte';
	import SiteFooter from '$lib/components/site/SiteFooter.svelte';
	import { Button } from '$lib/components/ui/button';
	import { inbox, limits, session, webPush } from '$lib/app/instance';
	import { localEmailMemory } from '$lib/app/session.svelte';
	import { startSeen } from '$lib/changelog/changelog';
	import { m } from '$lib/paraglide/messages';
	import { getLocale } from '$lib/paraglide/runtime';
	import type { LayoutProps } from './$types';

	let { children }: LayoutProps = $props();

	const pages = [
		{ href: resolve('/app'), label: m.app_nav_inbox, badge: true },
		{ href: resolve('/app/topics'), label: m.app_nav_topics, badge: false }
	];
	const accountHref = resolve('/app/account');

	// What's new: a browser that signed in before this list existed still gets its first pop-up (design/changelog.md).
	startSeen(localEmailMemory().get() !== null);

	// What arrived since the inbox was last open, from topics that aren't muted: the badge on its link.
	const followed = $derived(new Set((session.vault?.topics ?? []).filter((t) => !t.muted).map((t) => t.topic_id)));
	const fresh = $derived([...inbox.unseen.values()].filter((topicId) => followed.has(topicId)).length);

	// One live connection for the unlocked session, kept across pages: it follows the whole account from its cursor (muted topics
	// too, so muting and unmuting is instant and the server can't tell which are muted), and goes when the session locks or signs
	// out. The ciphertext cache it keeps stays when the session locks; signing out deletes it.
	$effect(() => {
		const token = session.status === 'unlocked' ? session.liveToken : null;
		const account = session.accountId;
		const topics = (session.vault?.topics ?? []).map((t) => t.topic_id);
		untrack(() => (token === null || account === null ? inbox.stop() : inbox.start(token, account, topics)));
	});

	$effect(() => {
		document.documentElement.lang = getLocale();
	});

	// This browser's push registration follows the newest session and the topics the vault mutes, and its kept keys (if on) the
	// vault's topics: sent again on every unlock and every change to the vault. Nothing when notifications are off here.
	$effect(() => {
		const vault = session.status === 'unlocked' ? session.vault : null;
		if (vault !== null) untrack(() => void webPush.sync().catch(() => undefined));
	});

	// The server's caps, which the topics page counts against and the send form offers lifetimes up to: once, when first unlocked.
	// The account's own plan and its paused topics: on unlock and whenever its topics change. Locked or signed out, they go.
	$effect(() => {
		if (session.status === 'unlocked') untrack(() => void limits.load());
	});
	$effect(() => {
		const token = session.status === 'unlocked' ? session.liveToken : null;
		// Adding or removing a topic can pause or bring back others, so each change to the vault asks again.
		const vault = session.vault;
		untrack(() => {
			if (token === null || vault === null) limits.forget();
			else void limits.refresh(token);
		});
	});

	async function signOut() {
		await session.signOut();
		await goto(resolve('/app/sign-in'));
	}
</script>

<!-- No page of the app belongs in a search engine: each sets its own title, and robots.txt keeps crawlers out (lib/site/pages.ts). -->
<svelte:head><meta name="robots" content="noindex" /></svelte:head>

<!-- Back online: reconnect now rather than at the end of the wait. Visible again: check the connection still works. -->
<svelte:window ononline={() => inbox.retryNow()} />
<svelte:document
	onvisibilitychange={() => {
		if (document.visibilityState === 'visible') inbox.wake();
	}}
/>

<div class="relative flex min-h-dvh flex-col">
	<!-- A faint dot grid behind the app, fading out down the page. -->
	<div
		class="pointer-events-none absolute inset-x-0 top-0 -z-10 h-[32rem] bg-dot-grid [mask-image:linear-gradient(to_bottom,black,transparent)]"
		aria-hidden="true"
	></div>

	<header class="border-b border-hairline bg-canvas/80">
		<div
			class="mx-auto flex min-h-14 max-w-5xl flex-wrap items-center justify-between gap-x-3 gap-y-2 px-4 py-2 sm:h-14 sm:flex-nowrap sm:py-0"
		>
			<Logo href={resolve('/app')} />
			{#if session.status === 'unlocked'}
				<nav
					aria-label={m.app_nav_label()}
					class="order-last flex w-full items-center gap-1 border-t border-dashed border-hairline pt-1.5 sm:order-none sm:mr-auto sm:ml-6 sm:w-auto sm:gap-0 sm:border-t-0 sm:pt-0"
				>
					{#each pages as link (link.href)}
						<a
							href={link.href}
							aria-current={page.url.pathname === link.href ? 'page' : undefined}
							class="border-b-2 border-transparent px-1.5 py-1 text-xs tracking-widest text-fg-muted uppercase hover:text-fg focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none aria-[current=page]:border-phosphor aria-[current=page]:text-fg sm:px-3"
						>
							{link.label()}
							{#if link.badge && fresh > 0}
								<span
									class="ml-1 inline-flex min-w-4 items-center justify-center bg-primary px-1 text-[0.625rem] leading-4 tracking-normal text-primary-foreground tabular-nums motion-safe:animate-in motion-safe:zoom-in-50"
									data-testid="inbox-badge"
								>
									{fresh > 99 ? '99+' : fresh}<span class="sr-only">&nbsp;{m.app_nav_inbox_new({ count: fresh })}</span>
								</span>
							{/if}
						</a>
					{/each}
				</nav>
			{/if}
			<div class="flex min-w-0 items-center gap-2 sm:gap-3">
				{#if session.status === 'unlocked'}
					<!-- The account page (and deleting the account), a tab like Inbox and Topics on a wide screen, an icon on a phone, where
					the header is narrow. The email it was signed in with is on the page itself. -->
					<a
						href={accountHref}
						aria-current={page.url.pathname === accountHref ? 'page' : undefined}
						class="grid size-7 shrink-0 place-items-center border-b-2 border-transparent text-xs tracking-widest text-fg-muted uppercase hover:text-fg focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none aria-[current=page]:border-phosphor aria-[current=page]:text-fg sm:flex sm:size-auto sm:px-3 sm:py-1"
					>
						<UserRound class="size-4 sm:hidden" strokeWidth={1.5} aria-hidden="true" />
						<span class="sr-only sm:not-sr-only">{m.app_account_link()}</span>
					</a>
				{:else if session.status === 'locked'}
					<span class="hidden truncate text-xs text-fg-muted sm:inline" data-testid="account-email">
						{session.email}
					</span>
				{/if}
				{#if session.status !== 'signed-out'}
					<Button variant="outline" size="sm" onclick={signOut}>
						<LogOut strokeWidth={1.5} aria-hidden="true" />
						<!-- The icon alone on a phone, where the header is narrow; the name stays for screen readers. -->
						<span class="sr-only sm:not-sr-only">{m.app_sign_out()}</span>
					</Button>
				{/if}
				<ThemeToggle />
			</div>
		</div>
	</header>

	<main class="mx-auto w-full max-w-5xl flex-1 px-4 py-10 sm:py-14">
		{@render children()}
	</main>

	<!-- The site's footer, on every page of the app, signed in or not: the way back to the website, the legal pages and the language
	stay in one place whatever the session does. The account page has its own language panel, which explains where the choice is
	kept, so the footer leaves the switcher to it. -->
	<SiteFooter app languages={page.url.pathname !== accountHref} />
</div>
