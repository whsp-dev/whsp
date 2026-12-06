<script lang="ts">
	import '../app.css';
	import { registerClientLocaleStrategy } from '$lib/i18n';
	import type { LayoutProps } from './$types';

	registerClientLocaleStrategy();

	let { children }: LayoutProps = $props();
</script>

{@render children()}
