<script lang="ts">
	import { onMount, type Snippet } from 'svelte';
	import { resolve } from '$app/paths';
	import * as Tabs from '$lib/components/ui/tabs';
	import { detectPlatform, PLATFORMS, type Platform } from '$lib/site/platform';
	import CodeBlock from './CodeBlock.svelte';
	import Section from './Section.svelte';
	import Tag from './Tag.svelte';

	// Install steps per platform, opened on the visitor's (a guess made in the browser; the prerendered page shows Linux). Tabs
	// follow the ARIA pattern through bits-ui: one Tab stop, arrows and Home/End move and pick. [onPlatform] tells the hero which
	// was picked, so its button can say "How to start" where there is no CLI.
	let { onPlatform }: { onPlatform?: (platform: Platform) => void } = $props();

	// No release exists yet: the version and the GitHub repository are placeholders until the first one (PLAN.md R7).
	const VERSION = '0.1.0';
	const RELEASES = `https://github.com/whsp-dev/whsp/releases/download/v${VERSION}`;

	const names: Record<Platform, string> = { macos: 'macOS', linux: 'Linux', windows: 'Windows', phone: 'Phone' };
	const spoken: Record<Platform, string> = { macos: 'macOS', linux: 'Linux', windows: 'Windows', phone: 'a phone' };

	let platform = $state<Platform>('linux');
	let detected = $state<Platform | null>(null);

	const macInstall = `curl -fsSLO ${RELEASES}/whsp-${VERSION}-macos-arm64.tar.gz
tar -xzf whsp-${VERSION}-macos-arm64.tar.gz
sudo install whsp-${VERSION}-macos-arm64/bin/whsp /usr/local/bin/`;

	const linuxInstall = `arch=$(uname -m | sed 's/x86_64/x64/;s/aarch64/arm64/')
curl -fsSLO ${RELEASES}/whsp-${VERSION}-linux-$arch.tar.gz
tar -xzf whsp-${VERSION}-linux-$arch.tar.gz
sudo install whsp-${VERSION}-linux-$arch/bin/whsp /usr/local/bin/`;

	const topicCommands = `whsp topics add alerts
whsp pub alerts "backup finished"`;

	const keyCommands = `whsp topics key alerts > publisher.env
# on the server, with WHSP_PUB_KEY from publisher.env
whsp pub "backup finished"`;

	function pick(next: string) {
		const found = PLATFORMS.find((p) => p === next);
		if (found === undefined) return;
		platform = found;
		onPlatform?.(found);
	}

	onMount(() => {
		const guess = detectPlatform({ userAgent: navigator.userAgent, maxTouchPoints: navigator.maxTouchPoints });
		detected = guess;
		pick(guess);
	});

	const appHref = resolve('/app');
</script>

{#snippet step(title: string, body: Snippet, tag?: Snippet)}
	<li
		class="relative pl-8 [counter-increment:step] before:absolute before:top-0 before:left-0 before:text-base before:font-semibold before:text-phosphor before:content-[counter(step)'.']"
	>
		<h3 class="mb-2 flex flex-wrap items-center gap-2 text-base font-semibold">
			{title}{@render tag?.()}
		</h3>
		{@render body()}
	</li>
{/snippet}

{#snippet account()}
	{#snippet body()}
		<p class="font-sans text-sm leading-relaxed text-fg-muted">
			In the <a class="link-quiet" href={appHref}>web app</a>. Keep the recovery key it shows you: it’s shown once.
		</p>
	{/snippet}
	{@render step('Make an account', body)}
{/snippet}

{#snippet cliSteps()}
	{#snippet login()}
		<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">
			It prints a link. Open it in the web app, check the code and approve.
		</p>
		<CodeBlock code="whsp login" label="Copy the sign-in command" />
	{/snippet}
	{#snippet topic()}
		<CodeBlock code={topicCommands} label="Copy the topic commands" />
	{/snippet}
	{#snippet key()}
		<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">
			On your machine, print the topic’s publish key. On the server, set it and send: no sign-in, no read access.
		</p>
		<CodeBlock code={keyCommands} label="Copy the publish key commands" />
	{/snippet}
	{@render step('Sign this machine in', login)}
	{@render step('Make a topic and send', topic)}
	{@render step('Give a server a send-only key', key)}
{/snippet}

{#snippet planned(text: string)}<Tag tone="planned">{text}</Tag>{/snippet}

{#snippet notice(title: string, text: string)}
	<div
		class="mb-5 border border-dashed border-hairline-strong px-4 py-3 font-sans text-sm leading-relaxed text-fg-muted"
	>
		<b class="text-fg">{title}</b>
		{text}
	</div>
{/snippet}

<Section
	id="start"
	title="Get started"
	intro="Two minutes: an account in the web app, then the CLI on the machines that send."
>
	<p class="mb-3 text-xs text-fg-muted" data-testid="detected-platform">
		{#if detected === null}
			Pick your platform.
		{:else if detected === platform}
			Detected {spoken[detected]}. Not right? Pick another.
		{:else}
			Showing instructions for {spoken[platform]}.
		{/if}
	</p>

	<Tabs.Root value={platform} onValueChange={pick} class="border border-hairline bg-surface">
		<Tabs.List aria-label="Your platform" class="border-b border-dashed border-hairline text-xs">
			{#each PLATFORMS as p (p)}
				<Tabs.Trigger value={p}>{names[p]}</Tabs.Trigger>
			{/each}
		</Tabs.List>

		<Tabs.Content value="macos" class="p-4 sm:p-5">
			<ol class="grid list-none gap-5 [counter-reset:step]">
				{@render account()}
				{#snippet mac()}
					<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">
						Apple silicon, from the release archive. Intel Macs: use the web app for now.
					</p>
					<CodeBlock code={macInstall} label="Copy the macOS install commands" />
					<p class="mt-2 font-sans text-sm leading-relaxed text-fg-muted">
						Planned: <code class="font-mono text-fg">brew install whsp-dev/whsp/whsp</code>, once the first release is
						out.
					</p>
				{/snippet}
				{#snippet brew()}{@render planned('Homebrew planned')}{/snippet}
				{@render step('Install the CLI', mac, brew)}
				{@render cliSteps()}
			</ol>
		</Tabs.Content>

		<Tabs.Content value="linux" class="p-4 sm:p-5">
			<ol class="grid list-none gap-5 [counter-reset:step]">
				{@render account()}
				{#snippet linux()}
					<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">
						x86-64 and arm64 builds; the first line picks yours. apt, dnf and AUR packages are planned.
					</p>
					<CodeBlock code={linuxInstall} label="Copy the Linux install commands" />
				{/snippet}
				{#snippet packages()}{@render planned('packages planned')}{/snippet}
				{@render step('Install the CLI', linux, packages)}
				{@render cliSteps()}
			</ol>
		</Tabs.Content>

		<Tabs.Content value="windows" class="p-4 sm:p-5">
			{@render notice('There’s no Windows CLI.', 'Use the web app in your browser, or run the Linux CLI inside WSL.')}
			<ol class="grid list-none gap-5 [counter-reset:step]">
				{@render account()}
				{#snippet wsl()}
					<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">
						Install WSL from PowerShell, open Ubuntu, then follow the Linux steps.
					</p>
					<CodeBlock code="wsl --install" label="Copy the WSL install command" />
				{/snippet}
				{@render step('Optional: the CLI in WSL', wsl)}
			</ol>
		</Tabs.Content>

		<Tabs.Content value="phone" class="p-4 sm:p-5">
			{@render notice(
				'Android and iOS apps are coming soon.',
				'Today, open the web app in your phone’s browser to make an account and read your topics.'
			)}
			<ol class="grid list-none gap-5 [counter-reset:step]">
				{@render account()}
				{#snippet machines()}
					<p class="font-sans text-sm leading-relaxed text-fg-muted">
						Install the CLI on the server or laptop that sends: see the macOS and Linux tabs.
					</p>
				{/snippet}
				{@render step('Send from your machines', machines)}
			</ol>
		</Tabs.Content>
	</Tabs.Root>
</Section>
