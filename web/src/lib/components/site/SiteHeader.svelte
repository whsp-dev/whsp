<script lang="ts">
	import type { Snippet } from 'svelte';
	import { resolve } from '$app/paths';
	import Logo from '$lib/components/app/Logo.svelte';
	import ThemeToggle from '$lib/components/app/ThemeToggle.svelte';
	import { Button } from '$lib/components/ui/button';
	import { m } from '$lib/paraglide/messages';

	// The site's header, as the app's: the mark (to [logoHref]), the [nav] links, then the web app button with the theme switch last.
	let { logoHref, nav }: { logoHref: string; nav: Snippet } = $props();
</script>

<header class="border-b border-hairline bg-canvas/80">
	<div class="mx-auto flex h-14 w-full max-w-5xl items-center justify-between gap-3 px-4">
		<Logo href={logoHref} />
		<nav aria-label={m.site_header_nav_label()} class="mr-auto ml-2 flex items-center sm:ml-6">
			{@render nav()}
		</nav>
		<div class="flex min-w-0 items-center gap-3">
			<Button href={resolve('/app')} variant="outline" size="sm">{m.site_header_web_app()}</Button>
			<ThemeToggle />
		</div>
	</div>
</header>
