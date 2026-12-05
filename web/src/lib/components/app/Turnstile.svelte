<script lang="ts">
	import { onMount } from 'svelte';
	import { loadTurnstile, type TurnstileApi } from './turnstile';

	// The human check on sign-up. [token] is the pass to send with the form, or null until there is one (or after it expires).
	let {
		siteKey,
		token = $bindable(null),
		failed = $bindable(false)
	}: { siteKey: string; token?: string | null; failed?: boolean } = $props();

	let element: HTMLDivElement;
	let api: TurnstileApi | undefined;
	let widgetId: string | undefined;

	/** A token is good for one try: after a refused sign-up, get a new one. */
	export function reset(): void {
		token = null;
		if (api !== undefined && widgetId !== undefined) api.reset(widgetId);
	}

	onMount(() => {
		let gone = false;
		loadTurnstile().then(
			(loaded) => {
				if (gone) return;
				api = loaded;
				widgetId = loaded.render(element, {
					sitekey: siteKey,
					theme: document.documentElement.dataset.theme === 'light' ? 'light' : 'dark',
					callback: (value) => (token = value),
					'expired-callback': () => (token = null),
					'error-callback': () => (failed = true)
				});
			},
			() => (failed = true)
		);
		return () => {
			gone = true;
			if (api !== undefined && widgetId !== undefined) api.remove(widgetId);
		};
	});
</script>

<div bind:this={element} class="min-h-16"></div>
