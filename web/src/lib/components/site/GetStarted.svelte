<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import { onMount, type Snippet } from 'svelte';
	import { resolve } from '$app/paths';
	import * as Tabs from '$lib/components/ui/tabs';
	import { m } from '$lib/paraglide/messages';
	import { detectPlatform, PLATFORMS, type Platform } from '$lib/site/platform';
	import {
		APT_INSTALL,
		AUR,
		AUR_BINARY,
		AUR_SOURCE,
		BREW_INSTALL,
		DNF_INSTALL,
		RELEASE_FILES,
		VERSION
	} from '$lib/site/project';
	import CodeBlock from './CodeBlock.svelte';
	import DistroMark from './DistroMark.svelte';
	import Section from './Section.svelte';
	import StoreLinks from './StoreLinks.svelte';

	// Install steps per platform, opened on the visitor's (a guess made in the browser; the prerendered page shows Linux). Tabs
	// follow the ARIA pattern through bits-ui: one Tab stop, arrows and Home/End move and pick. [onPlatform] tells the hero which
	// was picked, so its button can say "How to start" where there is no CLI.
	let { onPlatform }: { onPlatform?: (platform: Platform) => void } = $props();

	// A tab's name, and the platform as a sentence names it.
	const names: Record<Platform, () => string> = {
		macos: m.site_start_tab_macos,
		linux: m.site_start_tab_linux,
		windows: m.site_start_tab_windows,
		phone: m.site_start_tab_phone
	};
	const spoken: Record<Platform, () => string> = {
		macos: m.site_start_platform_macos,
		linux: m.site_start_platform_linux,
		windows: m.site_start_platform_windows,
		phone: m.site_start_platform_phone
	};

	let platform = $state<Platform>('linux');
	let detected = $state<Platform | null>(null);

	const macInstall = `curl -fsSLO ${RELEASE_FILES}/whsp-${VERSION}-macos-arm64.tar.gz
tar -xzf whsp-${VERSION}-macos-arm64.tar.gz
sudo install whsp-${VERSION}-macos-arm64/bin/whsp /usr/local/bin/`;

	const linuxInstall = `arch=$(uname -m | sed 's/x86_64/x64/;s/aarch64/arm64/')
curl -fsSLO ${RELEASE_FILES}/whsp-${VERSION}-linux-$arch.tar.gz
tar -xzf whsp-${VERSION}-linux-$arch.tar.gz
sudo install whsp-${VERSION}-linux-$arch/bin/whsp /usr/local/bin/`;

	const BREW_ON_LINUX = 'https://docs.brew.sh/Homebrew-on-Linux';

	// Linux installs per distribution: the package repositories first, the archive and Homebrew for the rest. A browser doesn't
	// say which distribution it runs on, so it opens on Debian and Ubuntu, the most common.
	type Distro = 'debian' | 'fedora' | 'arch' | 'other';
	const DISTROS: readonly Distro[] = ['debian', 'fedora', 'arch', 'other'];
	const distroNames: Record<Distro, () => string> = {
		debian: m.site_start_distro_debian,
		fedora: m.site_start_distro_fedora,
		arch: m.site_start_distro_arch,
		other: m.site_start_distro_other
	};
	let distro = $state<Distro>('debian');
	const aurInstall = `yay -S ${AUR_BINARY}`;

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
	const stepList = 'grid grid-cols-[minmax(0,1fr)] list-none gap-5 [counter-reset:step]';
</script>

{#snippet step(title: string, body: Snippet, tag?: Snippet)}
	<li
		class="relative min-w-0 pl-8 [counter-increment:step] before:absolute before:top-0 before:left-0 before:text-base before:font-semibold before:text-phosphor before:content-[counter(step)'.']"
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
			<ParaglideMessage message={m.site_start_account_text} inputs={{}}>
				{#snippet link({ children }: Markup)}<a class="link-quiet" href={appHref}>{@render children?.()}</a>{/snippet}
			</ParaglideMessage>
		</p>
	{/snippet}
	{@render step(m.site_start_step_account(), body)}
{/snippet}

{#snippet cliSteps()}
	{#snippet login()}
		<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">
			{m.site_start_login_text()}
		</p>
		<CodeBlock code="whsp login" label={m.site_start_login_copy()} />
	{/snippet}
	{#snippet topic()}
		<CodeBlock code={topicCommands} label={m.site_start_topic_copy()} />
		<!-- Where the message shows up: the steps would otherwise only ever send. -->
		<p class="mt-2 font-sans text-sm leading-relaxed text-fg-muted">
			<ParaglideMessage message={m.site_start_topic_text} inputs={{ command: 'whsp sub' }}>
				{#snippet code({ children }: Markup)}<code class="font-mono text-fg">{@render children?.()}</code>{/snippet}
			</ParaglideMessage>
		</p>
	{/snippet}
	{#snippet key()}
		<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">
			{m.site_start_key_text()}
		</p>
		<CodeBlock code={keyCommands} label={m.site_start_key_copy()} />
	{/snippet}
	{@render step(m.site_start_step_login(), login)}
	{@render step(m.site_start_step_topic(), topic)}
	{@render step(m.site_start_step_key(), key)}
{/snippet}

<!-- A notice above a tab's steps: its message starts with a {#lead} sentence in bold. -->
{#snippet notice(body: Snippet)}
	<div
		class="mb-5 border border-dashed border-hairline-strong px-4 py-3 font-sans text-sm leading-relaxed text-fg-muted"
	>
		{@render body()}
	</div>
{/snippet}

{#snippet lead({ children }: Markup)}<b class="text-fg">{@render children?.()}</b>{/snippet}

<!-- Top level, not inside Tabs.Content, which would take them as its own props. -->
<!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- the AUR is an outside URL, which resolve() doesn't apply to. -->
{#snippet aurLink({ children }: Markup)}<a class="link-quiet" href={AUR}>{@render children?.()}</a>{/snippet}
{#snippet inlineCode({ children }: Markup)}<code class="font-mono text-fg">{@render children?.()}</code>{/snippet}
{#snippet noWindowsCli()}
	<ParaglideMessage message={m.site_start_windows_notice} inputs={{}} {lead} />
{/snippet}

<Section id="start" title={m.site_start_title()} intro={m.site_start_intro()}>
	<p class="mb-3 text-xs text-fg-muted" data-testid="detected-platform">
		{#if detected === null}
			{m.site_start_pick()}
		{:else if detected === platform}
			{m.site_start_detected({ platform: spoken[detected]() })}
		{:else}
			{m.site_start_showing({ platform: spoken[platform]() })}
		{/if}
	</p>

	<Tabs.Root value={platform} onValueChange={pick} class="border border-hairline bg-surface">
		<Tabs.List aria-label={m.site_start_tabs_label()} class="border-b border-dashed border-hairline text-xs">
			{#each PLATFORMS as p (p)}
				<Tabs.Trigger value={p}>{names[p]()}</Tabs.Trigger>
			{/each}
		</Tabs.List>

		<Tabs.Content value="macos" class="p-4 sm:p-5">
			<ol class={stepList}>
				{@render account()}
				{#snippet mac()}
					<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">
						{m.site_start_mac_text()}
					</p>
					<CodeBlock code={BREW_INSTALL} label={m.site_start_brew_copy()} />
					<p class="mt-4 mb-2 font-sans text-sm leading-relaxed text-fg-muted">
						{m.site_start_mac_archive()}
					</p>
					<CodeBlock code={macInstall} label={m.site_start_mac_copy()} />
				{/snippet}
				{@render step(m.site_start_step_install(), mac)}
				{@render cliSteps()}
			</ol>
		</Tabs.Content>

		<Tabs.Content value="linux" class="p-4 sm:p-5">
			<ol class={stepList}>
				{@render account()}
				{#snippet linux()}
					<Tabs.Root
						value={distro}
						onValueChange={(next) => (distro = DISTROS.find((d) => d === next) ?? distro)}
						class="border border-dashed border-hairline"
					>
						<Tabs.List aria-label={m.site_start_distro_label()} class="border-b border-dashed border-hairline text-xs">
							{#each DISTROS as d (d)}
								<Tabs.Trigger value={d}>
									{#if d === 'debian'}
										<DistroMark distro="debian" /><DistroMark distro="ubuntu" />
									{:else if d === 'fedora'}
										<DistroMark distro="fedora" /><DistroMark distro="redhat" />
									{:else if d === 'arch'}
										<DistroMark distro="arch" />
									{:else}
										<DistroMark distro="linux" />
									{/if}
									{distroNames[d]()}
								</Tabs.Trigger>
							{/each}
						</Tabs.List>

						<Tabs.Content value="debian" class="p-3 sm:p-4">
							<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">{m.site_start_repo_text()}</p>
							<CodeBlock code={APT_INSTALL} label={m.site_start_apt_copy()} />
						</Tabs.Content>

						<Tabs.Content value="fedora" class="p-3 sm:p-4">
							<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">{m.site_start_repo_text()}</p>
							<CodeBlock code={DNF_INSTALL} label={m.site_start_dnf_copy()} />
						</Tabs.Content>

						<Tabs.Content value="arch" class="p-3 sm:p-4">
							<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">
								<ParaglideMessage
									message={m.site_start_aur_text}
									inputs={{ binary: AUR_BINARY, source: AUR_SOURCE }}
									link={aurLink}
									code={inlineCode}
								/>
							</p>
							<CodeBlock code={aurInstall} label={m.site_start_aur_copy()} />
						</Tabs.Content>

						<Tabs.Content value="other" class="p-3 sm:p-4">
							<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">
								{m.site_start_linux_text()}
							</p>
							<CodeBlock code={linuxInstall} label={m.site_start_linux_copy()} />
							<p class="mt-2 font-sans text-sm leading-relaxed text-fg-muted">
								<!-- eslint-disable svelte/no-navigation-without-resolve -- release files are outside URLs, which resolve() doesn't apply to. -->
								<ParaglideMessage message={m.site_start_linux_downloads} inputs={{}}>
									{#snippet x64({ children }: Markup)}<a
											class="link-quiet"
											href={`${RELEASE_FILES}/whsp-${VERSION}-linux-x64.tar.gz`}
										>
											{@render children?.()}
										</a>{/snippet}
									{#snippet arm64({ children }: Markup)}<a
											class="link-quiet"
											href={`${RELEASE_FILES}/whsp-${VERSION}-linux-arm64.tar.gz`}
										>
											{@render children?.()}
										</a>{/snippet}
									{#snippet sums({ children }: Markup)}<a class="link-quiet" href={`${RELEASE_FILES}/SHA256SUMS`}>
											{@render children?.()}
										</a>{/snippet}
								</ParaglideMessage>
							</p>
							<p class="mt-4 mb-2 font-sans text-sm leading-relaxed text-fg-muted">
								<ParaglideMessage message={m.site_start_linux_brew} inputs={{}}>
									{#snippet link({ children }: Markup)}<a class="link-quiet" href={BREW_ON_LINUX}>
											{@render children?.()}
										</a>{/snippet}
								</ParaglideMessage>
								<!-- eslint-enable svelte/no-navigation-without-resolve -->
							</p>
							<CodeBlock code={BREW_INSTALL} label={m.site_start_brew_copy()} />
						</Tabs.Content>
					</Tabs.Root>
				{/snippet}
				{@render step(m.site_start_step_install(), linux)}
				{@render cliSteps()}
			</ol>
		</Tabs.Content>

		<Tabs.Content value="windows" class="p-4 sm:p-5">
			{@render notice(noWindowsCli)}
			<ol class={stepList}>
				{@render account()}
				{#snippet wsl()}
					<p class="mb-2 font-sans text-sm leading-relaxed text-fg-muted">
						{m.site_start_wsl_text()}
					</p>
					<CodeBlock code="wsl --install" label={m.site_start_wsl_copy()} />
				{/snippet}
				{@render step(m.site_start_step_wsl(), wsl)}
			</ol>
		</Tabs.Content>

		<Tabs.Content value="phone" class="p-4 sm:p-5">
			<ol class={stepList}>
				{#snippet app()}
					<p class="font-sans text-sm leading-relaxed text-fg-muted">
						{m.site_start_app_text()}
					</p>
					<StoreLinks class="mt-2" />
				{/snippet}
				{@render step(m.site_start_step_app(), app)}
				{#snippet phoneAccount()}
					<p class="font-sans text-sm leading-relaxed text-fg-muted">
						{m.site_start_account_phone_text()}
					</p>
				{/snippet}
				{@render step(m.site_start_step_account(), phoneAccount)}
				{#snippet machines()}
					<p class="font-sans text-sm leading-relaxed text-fg-muted">
						{m.site_start_machines_text()}
					</p>
				{/snippet}
				{@render step(m.site_start_step_machines(), machines)}
			</ol>
		</Tabs.Content>
	</Tabs.Root>
</Section>
