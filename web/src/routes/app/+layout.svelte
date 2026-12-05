<script lang="ts">
	import LogOut from '@lucide/svelte/icons/log-out';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import ThemeToggle from '$lib/components/app/ThemeToggle.svelte';
	import { Button } from '$lib/components/ui/button';
	import { session } from '$lib/app/instance';
	import type { LayoutProps } from './$types';

	let { children }: LayoutProps = $props();

	async function signOut() {
		await session.signOut();
		await goto(resolve('/app/sign-in'));
	}
</script>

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
			<div class="flex min-w-0 items-center gap-3">
				{#if session.status !== 'signed-out'}
					<span class="hidden truncate text-xs text-fg-muted sm:inline" data-testid="account-email">
						{session.email}
					</span>
					<Button variant="outline" size="sm" onclick={signOut}>
						<LogOut strokeWidth={1.5} aria-hidden="true" />
						Sign out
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
