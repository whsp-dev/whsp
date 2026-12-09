<script lang="ts">
	import { onMount } from 'svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import ChangeKindTag from '$lib/components/app/ChangeKindTag.svelte';
	import * as AlertDialog from '$lib/components/ui/alert-dialog';
	import { Button } from '$lib/components/ui/button';
	import {
		newestRelease,
		popupChanges,
		readSeen,
		SEEN_KEY,
		sentence,
		unseenReleases,
		writeSeen
	} from '$lib/changelog/changelog';
	import { m } from '$lib/paraglide/messages';
	import { getLocale } from '$lib/paraglide/runtime';

	// The pop-up after an update (design/changelog.md, When the pop-up shows): once, over the inbox, when a release this browser
	// hasn't shown has a notable change; what a browser new here has seen is set as the app loads (startSeen). Got it, See every
	// change or Escape keep the newest as seen; a tab closed first leaves it to show next time. bits-ui's Action and a bound
	// `open` set here don't close it or call onOpenChange, so the buttons do both themselves.
	const newest = newestRelease();
	const seen = readSeen();
	const { shown, more } = popupChanges(unseenReleases(seen));
	let open = $state(false);

	onMount(() => {
		if (shown.length > 0) open = true;
		if (newest === null) return;
		// Another tab closed it: this one closes too.
		const closeElsewhere = (event: StorageEvent) => {
			if (event.key === SEEN_KEY && readSeen() === newest.id) open = false;
		};
		addEventListener('storage', closeElsewhere);
		return () => removeEventListener('storage', closeElsewhere);
	});

	function close(next: boolean) {
		if (!next && newest !== null) writeSeen(newest.id);
	}

	function dismiss() {
		close(false);
		open = false;
	}

	function seeAll() {
		dismiss();
		void goto(resolve('/app/changes'));
	}
</script>

{#if shown.length > 0}
	<AlertDialog.Root bind:open onOpenChange={close}>
		<AlertDialog.Content class="border-t-phosphor">
			<div class="grid gap-1">
				<AlertDialog.Title class="text-sm font-semibold">{m.changes_popup_title()}</AlertDialog.Title>
				<AlertDialog.Description class="font-sans text-sm text-fg-muted">
					{m.changes_popup_description()}
				</AlertDialog.Description>
			</div>
			<ul class="grid">
				{#each shown as change (change.id)}
					<li class="grid justify-items-start gap-1.5 border-dashed border-hairline py-2.5 not-first:border-t">
						<ChangeKindTag kind={change.kind} />
						<span class="font-sans text-sm">{sentence(change, getLocale())}</span>
					</li>
				{/each}
			</ul>
			{#if more > 0}<p class="text-xs text-fg-muted">{m.changes_popup_more({ count: more })}</p>{/if}
			<div class="flex flex-wrap justify-end gap-2">
				<Button variant="outline" onclick={seeAll}>{m.changes_popup_all()}</Button>
				<Button onclick={dismiss}>{m.changes_popup_ok()}</Button>
			</div>
		</AlertDialog.Content>
	</AlertDialog.Root>
{/if}
