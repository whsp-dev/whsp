<script lang="ts">
	import Moon from '@lucide/svelte/icons/moon';
	import Sun from '@lucide/svelte/icons/sun';
	import { Button } from '$lib/components/ui/button';

	// Dark by default; paper light on request. The choice lives on <html data-theme>, so it holds across the app's pages.
	type Theme = 'dark' | 'light';
	let theme = $state<Theme>(
		typeof document !== 'undefined' && document.documentElement.dataset.theme === 'light' ? 'light' : 'dark'
	);
	const next = $derived<Theme>(theme === 'dark' ? 'light' : 'dark');

	function toggle() {
		theme = next;
		document.documentElement.dataset.theme = theme;
	}
</script>

<Button variant="ghost" size="icon" onclick={toggle} aria-label={`Switch to the ${next} theme`}>
	{#if theme === 'dark'}
		<Sun strokeWidth={1.5} aria-hidden="true" />
	{:else}
		<Moon strokeWidth={1.5} aria-hidden="true" />
	{/if}
</Button>
