<script lang="ts">
	// The whsp mark as a link: a `w` drawn as a sound wave that fades out, then the name. The app's header and the site's use it.
	// The mark's colour is `currentColor` (phosphor), so it follows the theme; the master files are in design/logo/.
	let { href }: { href: string } = $props();
	const fade = $props.id();
</script>

<!-- eslint-disable svelte/no-navigation-without-resolve -- The page that uses it resolves [href], or passes a fragment. -->
<a
	{href}
	class="flex items-center gap-2 text-sm font-semibold tracking-tight focus-visible:ring-3 focus-visible:ring-ring/50"
>
	<svg class="size-6 text-phosphor" viewBox="0 0 32 32" aria-hidden="true">
		<defs>
			<linearGradient id={fade} x1="4" y1="0" x2="28" y2="0" gradientUnits="userSpaceOnUse">
				<stop offset="0" stop-color="currentColor" />
				<stop offset="1" stop-color="currentColor" stop-opacity="0.45" />
			</linearGradient>
		</defs>
		<path
			d="M4 9L9 23L14 11L19 21L23.5 14L27.5 18.5"
			fill="none"
			stroke="url(#{fade})"
			stroke-width="2.5"
			stroke-miterlimit="10"
		/>
	</svg>
	whsp
</a>
<!-- eslint-enable svelte/no-navigation-without-resolve -->
