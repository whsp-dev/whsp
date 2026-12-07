<script lang="ts">
	import LockKeyhole from '@lucide/svelte/icons/lock-keyhole';
	import { onMount } from 'svelte';
	import EmptyState from '$lib/components/app/EmptyState.svelte';
	import Footnote from '$lib/components/app/Footnote.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import ReleasePanel from '$lib/components/app/ReleasePanel.svelte';
	import { newestRelease, readSeen, unseenReleases, writeSeen } from '$lib/changelog/changelog';
	import { RELEASES } from '$lib/changelog/releases';
	import { m } from '$lib/paraglide/messages';

	// What's new (design/changelog.md): every web release, newest first, open to anyone. Those this browser hadn't shown are
	// marked; opening the page shows them, so it keeps the newest as seen.
	const unseen = new Set(unseenReleases(readSeen()).map((release) => release.id));

	onMount(() => {
		const newest = newestRelease();
		if (newest !== null) writeSeen(newest.id);
	});
</script>

<svelte:head><title>{m.page_title({ page: m.changes_title() })}</title></svelte:head>

<div class="grid grid-cols-[minmax(0,1fr)] gap-10">
	<PageHeading title={m.changes_title()}>{m.changes_intro()}</PageHeading>
	{#if RELEASES.length === 0}
		<EmptyState title={m.changes_empty_title()}>{m.changes_empty_body()}</EmptyState>
	{:else}
		<div class="grid gap-4">
			{#each RELEASES as release (release.id)}
				<ReleasePanel {release} unseen={unseen.has(release.id)} />
			{/each}
		</div>
	{/if}
	<Footnote icon={LockKeyhole}>{m.changes_footnote()}</Footnote>
</div>
