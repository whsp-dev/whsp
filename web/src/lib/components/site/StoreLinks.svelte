<script lang="ts">
	import { m } from '$lib/paraglide/messages';
	import { PLAY_STORE } from '$lib/site/project';
	import StoreMark from './StoreMark.svelte';
	import Tag from './Tag.svelte';

	// Where the phone apps are: the Android app's link to Google Play, and the App Store, marked coming soon until the iPhone app is
	// out. Each with its store's mark. [class] adds to the row.
	let { class: className }: { class?: string } = $props();
</script>

<ul class={['flex flex-wrap items-center gap-x-5 gap-y-2 font-mono text-sm', className]}>
	<li>
		<!-- eslint-disable svelte/no-navigation-without-resolve -- PLAY_STORE is an outside URL, which resolve() doesn't apply to. -->
		<a class="inline-flex items-center gap-[0.5em] link-quiet" href={PLAY_STORE}>
			<StoreMark store="play" />{m.site_store_play()}
		</a>
		<!-- eslint-enable svelte/no-navigation-without-resolve -->
	</li>
	<li class="inline-flex items-center gap-[0.5em] text-fg-muted">
		<StoreMark store="appstore" />{m.site_store_appstore()}
		<Tag tone="planned">{m.site_store_soon()}</Tag>
	</li>
</ul>
