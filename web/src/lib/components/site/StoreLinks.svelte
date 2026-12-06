<script lang="ts">
	import { m } from '$lib/paraglide/messages';
	import { APP_STORE, PLAY_STORE } from '$lib/site/project';
	import StoreMark from './StoreMark.svelte';

	// Where the phone apps are: the Android app's link to Google Play and the iPhone and iPad app's to the App Store, each with its
	// store's mark. [short] names the stores alone, for a narrow place. [class] adds to the row.
	let { short = false, class: className }: { short?: boolean; class?: string } = $props();
</script>

{#snippet store(href: string, mark: 'play' | 'appstore', label: string)}
	<li>
		<!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- A store is an outside URL, which resolve() doesn't apply to. -->
		<a class="inline-flex items-center gap-[0.5em] link-quiet" {href}><StoreMark store={mark} />{label}</a>
	</li>
{/snippet}

<ul class={['flex flex-wrap items-center gap-x-5 gap-y-2 font-mono text-sm', className]}>
	{@render store(PLAY_STORE, 'play', short ? m.site_store_play_short() : m.site_store_play())}
	{@render store(APP_STORE, 'appstore', short ? m.site_store_appstore_short() : m.site_store_appstore())}
</ul>
