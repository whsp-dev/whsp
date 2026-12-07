<script lang="ts">
	import Panel from '$lib/components/app/Panel.svelte';
	import ChangeKindTag from '$lib/components/app/ChangeKindTag.svelte';
	import { sentence, type Release } from '$lib/changelog/changelog';
	import { dateLocale } from '$lib/i18n';
	import { m } from '$lib/paraglide/messages';
	import { getLocale } from '$lib/paraglide/runtime';

	// One release on the What's new page: its date in the strip, then each change with its kind. [unseen]: a release this browser
	// hadn't shown, which lights the rule and says so.
	let { release, unseen = false }: { release: Release; unseen?: boolean } = $props();

	// A release's date is a calendar day (UTC), so it's shown as that day wherever the reader is.
	const date = $derived(
		new Date(`${release.date}T00:00:00Z`).toLocaleDateString(dateLocale(), {
			day: 'numeric',
			month: 'short',
			year: 'numeric',
			timeZone: 'UTC'
		})
	);
</script>

<Panel label={date} meta={unseen ? m.changes_unseen() : undefined} active={unseen} labelled>
	<ul class="grid">
		{#each release.changes as change (change.id)}
			<li
				class="grid gap-1.5 border-dashed border-hairline py-2 not-first:border-t first:pt-0 last:pb-0 sm:grid-cols-[5rem_minmax(0,1fr)] sm:gap-3"
			>
				<span><ChangeKindTag kind={change.kind} /></span>
				<span class="font-sans text-sm">{sentence(change, getLocale())}</span>
			</li>
		{/each}
	</ul>
</Panel>
