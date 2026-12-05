<script lang="ts">
	import Moon from '@lucide/svelte/icons/moon';
	import Sun from '@lucide/svelte/icons/sun';
	import { Button } from '$lib/components/ui/button';
	import { Separator } from '$lib/components/ui/separator';

	// A placeholder until the landing page (PLAN.md W3): it shows the look, dark by default and paper light, and nothing else.
	type Theme = 'dark' | 'light';
	let theme = $state<Theme>('dark');
	const next = $derived<Theme>(theme === 'dark' ? 'light' : 'dark');

	function toggleTheme() {
		theme = next;
		document.documentElement.dataset.theme = theme;
	}
</script>

<svelte:head>
	<title>whsp</title>
	<meta name="description" content="Zero-knowledge, end-to-end encrypted push notifications." />
</svelte:head>

<div class="flex min-h-dvh flex-col">
	<header class="border-b border-hairline">
		<div class="mx-auto flex h-12 max-w-5xl items-center justify-between px-4">
			<span class="text-sm font-semibold tracking-tight"><span class="text-phosphor">&gt;_</span> whsp</span>
			<Button variant="ghost" size="icon" onclick={toggleTheme} aria-label={`Switch to the ${next} theme`}>
				{#if theme === 'dark'}
					<Sun strokeWidth={1.5} aria-hidden="true" />
				{:else}
					<Moon strokeWidth={1.5} aria-hidden="true" />
				{/if}
			</Button>
		</div>
	</header>

	<main class="mx-auto w-full max-w-5xl flex-1 px-4 py-16">
		<p class="text-xs tracking-widest text-phosphor uppercase">Under construction</p>
		<h1 class="mt-3 text-3xl font-semibold tracking-tight">whsp</h1>
		<p class="mt-4 max-w-xl font-sans text-fg-muted">Zero-knowledge, end-to-end encrypted push notifications.</p>

		<section aria-label="Sample" class="mt-10 max-w-2xl border border-t-2 border-hairline border-t-phosphor bg-surface">
			<div
				class="flex items-center justify-between border-b border-dashed border-hairline px-4 py-2 text-xs text-fg-muted"
			>
				<span>sealed box</span>
				<span>v1</span>
			</div>
			<pre class="overflow-x-auto px-4 py-3 text-sm"><code
					><span class="text-fg-muted">$</span> whsp pub --pub whsp_pub_… "deploy done"</code
				></pre>
		</section>
	</main>

	<Separator />
	<footer class="mx-auto w-full max-w-5xl px-4 py-4 text-xs text-fg-muted">whsp.dev</footer>
</div>
