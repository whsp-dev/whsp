<script lang="ts">
	import History from '@lucide/svelte/icons/history';
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import { tick } from 'svelte';
	import { Button } from '$lib/components/ui/button';
	import { m } from '$lib/paraglide/messages';
	import Notice from './Notice.svelte';

	// The end of a list that pages (docs/MOBILE.md, decision 10): a real button that loads the next older page, and presses itself
	// when it scrolls into view, so mouse and touch readers just scroll while keyboard and screen-reader users have a button to reach
	// and press. A page that fails says why, and the same button tries it again (it no longer presses itself until it's pressed).
	// The end of the history says so instead. A polite live region says what each page added.
	let {
		more,
		loading,
		error,
		announcement,
		onload,
		auto = true,
		label = m.inbox_load_older(),
		end
	}: {
		/** Whether older messages are left. */
		more: boolean;
		loading: boolean;
		/** Why the last page failed, for people; null when it didn't. */
		error: string | null;
		/** What the last page added. */
		announcement: string;
		onload: () => void;
		/** Whether it presses itself when it scrolls into view. */
		auto?: boolean;
		label?: string;
		/** What the end of the history says. */
		end: string;
	} = $props();

	let button = $state<HTMLElement | null>(null);
	let ending = $state<HTMLElement | null>(null);
	let inView = $state(false);
	/** The button had focus when it went: its place takes it. */
	let refocus = false;

	// Pressed by scrolling: a little before it's on screen, so the next page is usually in by the time the reader gets there.
	$effect(() => {
		const target = button;
		if (target === null || typeof IntersectionObserver === 'undefined') return;
		const observer = new IntersectionObserver(
			(entries) => {
				for (const entry of entries) inView = entry.isIntersecting;
			},
			{ rootMargin: '0px 0px 25% 0px' }
		);
		observer.observe(target);
		return () => {
			observer.disconnect();
			inView = false;
		};
	});

	// Still in view once a page is in (it was short, or every message in it is filtered out here): load the next.
	$effect(() => {
		if (inView && auto && more && !loading && error === null) onload();
	});

	// The button goes at the end of the history: focus moves to what took its place rather than to the top of the page. Noted
	// before the button leaves the page, which takes its focus with it.
	$effect.pre(() => {
		if (!more && button !== null && document.activeElement === button) refocus = true;
	});
	$effect(() => {
		if (more || !refocus) return;
		refocus = false;
		void tick().then(() => ending?.focus());
	});
</script>

<div class="grid justify-items-center gap-3">
	{#if more}
		{#if error !== null}
			<Notice tone="danger" class="w-full">{error}</Notice>
		{/if}
		<Button
			bind:ref={button}
			variant="outline"
			aria-disabled={loading}
			onclick={() => {
				if (!loading) onload();
			}}
			data-testid="load-older"
		>
			{#if loading}
				<LoaderCircle class="motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />
			{:else}
				<History strokeWidth={1.5} aria-hidden="true" />
			{/if}
			{label}
		</Button>
	{:else}
		<p
			bind:this={ending}
			tabindex="-1"
			class="text-center font-sans text-xs text-fg-muted outline-none"
			data-testid="history-end"
		>
			{end}
		</p>
	{/if}
	<p role="status" class="sr-only">{announcement}</p>
</div>
