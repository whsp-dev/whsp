<script lang="ts">
	import LogOut from '@lucide/svelte/icons/log-out';
	import { untrack } from 'svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import ThemeToggle from '$lib/components/app/ThemeToggle.svelte';
	import { Button } from '$lib/components/ui/button';
	import { inbox, session } from '$lib/app/instance';
	import type { LayoutProps } from './$types';

	let { children }: LayoutProps = $props();

	const pages = [
		{ href: resolve('/app'), label: 'Inbox' },
		{ href: resolve('/app/topics'), label: 'Topics' }
	];

	// What arrived since the inbox was last open, from topics that aren't muted: the badge on its link.
	const followed = $derived(new Set((session.vault?.topics ?? []).filter((t) => !t.muted).map((t) => t.topic_id)));
	const fresh = $derived(inbox.messages.filter((m) => inbox.unseen.has(m.id) && followed.has(m.topicId)).length);

	// One live connection for the unlocked session, kept across pages: it follows every vault topic (muted ones too, so muting and
	// unmuting is instant and the server can't tell which are muted), and goes when the session locks or signs out.
	$effect(() => {
		const token = session.status === 'unlocked' ? session.liveToken : null;
		const topics = session.vault?.topics ?? [];
		untrack(() => (token === null ? inbox.stop() : inbox.start(token, topics)));
	});

	async function signOut() {
		await session.signOut();
		await goto(resolve('/app/sign-in'));
	}
</script>

<!-- Back online: reconnect now rather than at the end of the wait. -->
<svelte:window ononline={() => inbox.retryNow()} />

<div class="relative flex min-h-dvh flex-col">
	<!-- A faint dot grid behind the app, fading out down the page. -->
	<div
		class="pointer-events-none absolute inset-x-0 top-0 -z-10 h-[32rem] bg-dot-grid [mask-image:linear-gradient(to_bottom,black,transparent)]"
		aria-hidden="true"
	></div>

	<header class="border-b border-hairline bg-canvas/80">
		<div class="mx-auto flex h-14 max-w-5xl items-center justify-between gap-3 px-4">
			<a
				href={resolve('/app')}
				class="flex items-center gap-2 text-sm font-semibold tracking-tight focus-visible:ring-3 focus-visible:ring-ring/50"
			>
				<span class="border border-phosphor/60 px-1 text-phosphor" aria-hidden="true">&gt;_</span>
				whsp
			</a>
			{#if session.status === 'unlocked'}
				<nav aria-label="App" class="mr-auto ml-2 flex items-center sm:ml-6">
					{#each pages as link (link.href)}
						<a
							href={link.href}
							aria-current={page.url.pathname === link.href ? 'page' : undefined}
							class="border-b-2 border-transparent px-2 py-1 text-xs tracking-widest text-fg-muted uppercase hover:text-fg focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none aria-[current=page]:border-phosphor aria-[current=page]:text-fg sm:px-3"
						>
							{link.label}
							{#if link.label === 'Inbox' && fresh > 0}
								<span
									class="ml-1 inline-flex min-w-4 items-center justify-center bg-primary px-1 text-[0.625rem] leading-4 tracking-normal text-primary-foreground tabular-nums motion-safe:animate-in motion-safe:zoom-in-50"
									data-testid="inbox-badge"
								>
									{fresh > 99 ? '99+' : fresh}<span class="sr-only">&nbsp;new</span>
								</span>
							{/if}
						</a>
					{/each}
				</nav>
			{/if}
			<div class="flex min-w-0 items-center gap-3">
				{#if session.status !== 'signed-out'}
					<span class="hidden truncate text-xs text-fg-muted sm:inline" data-testid="account-email">
						{session.email}
					</span>
					<Button variant="outline" size="sm" onclick={signOut}>
						<LogOut strokeWidth={1.5} aria-hidden="true" />
						<!-- The icon alone on a phone, where the header is narrow; the name stays for screen readers. -->
						<span class="sr-only sm:not-sr-only">Sign out</span>
					</Button>
				{/if}
				<ThemeToggle />
			</div>
		</div>
	</header>

	<main class="mx-auto w-full max-w-5xl flex-1 px-4 py-10 sm:py-14">
		{@render children()}
	</main>

	<footer class="mx-auto w-full max-w-5xl px-4 py-4 text-center text-xs text-fg-muted">
		End-to-end encrypted: the server never sees your messages or your keys.
	</footer>
</div>
