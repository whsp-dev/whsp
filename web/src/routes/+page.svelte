<script lang="ts">
	import ThemeToggle from '$lib/components/app/ThemeToggle.svelte';

	// A placeholder until the landing page (PLAN.md W3): it shows the look in both themes, and nothing else.
</script>

<svelte:head>
	<title>whsp</title>
	<meta name="description" content="Zero-knowledge, end-to-end encrypted push notifications." />
</svelte:head>

<div class="flex min-h-dvh flex-col">
	<header class="border-b border-hairline">
		<div class="mx-auto flex h-12 max-w-5xl items-center justify-between px-4">
			<span class="text-sm font-semibold tracking-tight"><span class="text-phosphor">&gt;_</span> whsp</span>
			<ThemeToggle />
		</div>
	</header>

	<main class="mx-auto grid w-full max-w-2xl flex-1 content-center justify-items-center px-4 py-16 text-center">
		<p class="text-xs tracking-widest text-phosphor uppercase">Under construction</p>
		<h1 class="mt-3 text-3xl font-semibold tracking-tight">whsp</h1>
		<p class="mt-4 font-sans text-fg-muted">Zero-knowledge, end-to-end encrypted push notifications.</p>

		<section aria-label="Sample" class="mt-10 w-full border border-t-2 border-hairline border-t-phosphor bg-surface">
			<div
				class="flex items-center justify-between border-b border-dashed border-hairline px-4 py-2 text-xs text-fg-muted"
			>
				<span>sealed box</span>
				<span>v1</span>
			</div>
			<pre class="overflow-x-auto px-4 py-3 text-left text-sm"><code
					><span class="text-fg-muted">$</span> whsp pub --pub whsp_pub_… "deploy done"</code
				></pre>
		</section>
	</main>

	<footer class="px-4 py-4 text-center text-xs text-fg-muted">whsp.dev</footer>
</div>
