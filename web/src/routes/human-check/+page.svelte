<script lang="ts">
	import { onMount } from 'svelte';
	import { loadTurnstile } from '$lib/components/app/turnstile';
	import PageHead from '$lib/components/site/PageHead.svelte';
	import { m } from '$lib/paraglide/messages';
	import { getLocale } from '$lib/paraglide/runtime';

	// The human check alone, for the phone app's sign-up (docs/MOBILE.md, A2): Turnstile has no native Android library, so the app
	// shows this page in a WebView and takes the pass from it. The app gives the site key it read from /v1/config (`sitekey`) and
	// its theme (`theme`); the page hands each event to the app through the message listener the app adds as `whspApp`, which only
	// this site's origin can reach. Opened in a browser, it just shows the widget. It fills the frame the app gives it, on the
	// surface of the card the app puts it in.
	interface AppBridge {
		postMessage(message: string): void;
	}

	let element: HTMLDivElement;
	let failed = $state(false);

	function tell(message: { type: 'token'; token: string } | { type: 'expired' } | { type: 'error' }) {
		const bridge = (window as unknown as { whspApp?: AppBridge }).whspApp;
		bridge?.postMessage(JSON.stringify(message));
	}

	onMount(() => {
		document.documentElement.lang = getLocale();
		const query = new URLSearchParams(location.search);
		const theme = query.get('theme') === 'light' ? 'light' : 'dark';
		document.documentElement.dataset.theme = theme;
		const siteKey = query.get('sitekey');
		const fail = () => {
			failed = true;
			tell({ type: 'error' });
		};
		if (siteKey === null || siteKey === '') {
			fail();
			return;
		}
		loadTurnstile().then(
			(api) =>
				api.render(element, {
					sitekey: siteKey,
					theme,
					size: 'flexible',
					callback: (token) => tell({ type: 'token', token }),
					'expired-callback': () => tell({ type: 'expired' }),
					'error-callback': fail
				}),
			fail
		);
	});
</script>

<PageHead title={m.page_title({ page: m.human_check_title() })} indexed={false} />

<main class="min-h-dvh bg-surface">
	<h1 class="sr-only">{m.human_check_title()}</h1>
	<div bind:this={element} class="min-h-16"></div>
	{#if failed}
		<p class="font-sans text-sm text-danger">{m.human_check_failed()}</p>
	{/if}
</main>
