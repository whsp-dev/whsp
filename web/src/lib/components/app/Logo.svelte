<script lang="ts">
	// The whsp mark as a link: `>_` in a phosphor box, then the name. The app's header and the site's use it.
	let { href }: { href: string } = $props();
</script>

<!-- eslint-disable svelte/no-navigation-without-resolve -- The page that uses it resolves [href], or passes a fragment. -->
<a
	{href}
	class="flex items-center gap-2 text-sm font-semibold tracking-tight focus-visible:ring-3 focus-visible:ring-ring/50"
>
	<span class="border border-phosphor/60 px-1 text-phosphor" aria-hidden="true">&gt;_</span>
	whsp
</a>
<!-- eslint-enable svelte/no-navigation-without-resolve -->
