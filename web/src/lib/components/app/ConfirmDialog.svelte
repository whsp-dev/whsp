<script lang="ts">
	import type CircleAlert from '@lucide/svelte/icons/circle-alert';
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import * as AlertDialog from '$lib/components/ui/alert-dialog';
	import { Button } from '$lib/components/ui/button';
	import FormAlert from './FormAlert.svelte';

	// The one confirm before an action that can't be undone (a delete, a new webhook URL): it asks, and stays while the action runs.
	// Its own button carries its action's [icon], and its spinner takes the icon's place ([busy], so the button keeps its size) until the caller says it's done, and meanwhile Keep it is off and Escape and a click outside do
	// nothing. A refusal ([error]) shows under the description, and the button can be pressed again. The caller closes it when the
	// action is done; then [ondone] runs, and focus is the caller's to move (to whatever took a deleted item's place), never back to
	// a button that has gone. Without [ondone], and always after Keep it or Escape, focus goes back to the button that opened it.
	let {
		open = $bindable(false),
		title,
		description,
		keep,
		confirm,
		icon: Icon,
		busy = false,
		error = null,
		destructive = true,
		onconfirm,
		ondone
	}: {
		open?: boolean;
		title: string;
		description: string;
		keep: string;
		confirm: string;
		icon: typeof CircleAlert;
		busy?: boolean;
		error?: string | null;
		destructive?: boolean;
		onconfirm: () => void;
		ondone?: () => void;
	} = $props();

	/** Whether the person closed it (Keep it, Escape) rather than the caller once the action was done. */
	let dismissed = false;

	function closed(event: Event) {
		const byPerson = dismissed;
		dismissed = false;
		if (byPerson || ondone === undefined) return;
		event.preventDefault();
		ondone();
	}
</script>

<AlertDialog.Root bind:open onOpenChange={(next) => (dismissed = !next)}>
	<AlertDialog.Content
		aria-busy={busy}
		data-testid="confirm-dialog"
		onEscapeKeydown={(event: KeyboardEvent) => {
			if (busy) event.preventDefault();
		}}
		onCloseAutoFocus={closed}
	>
		<AlertDialog.Title class="text-sm font-semibold">{title}</AlertDialog.Title>
		<AlertDialog.Description class="font-sans text-sm text-fg-muted">{description}</AlertDialog.Description>
		<FormAlert message={error} />
		<div class="flex justify-end gap-2">
			<AlertDialog.Cancel disabled={busy}>
				{#snippet child({ props })}<Button variant="outline" {...props}>{keep}</Button>{/snippet}
			</AlertDialog.Cancel>
			<AlertDialog.Action
				onclick={() => {
					if (!busy) onconfirm();
				}}
			>
				<!-- Not disabled while busy: a disabled button drops the focus a keyboard press put on it. -->
				{#snippet child({ props })}<Button
						variant={destructive ? 'destructive' : 'default'}
						{...props}
						aria-busy={busy}
						aria-disabled={busy}
					>
						{#if busy}<LoaderCircle class="motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />{:else}<Icon
								strokeWidth={1.5}
								aria-hidden="true"
							/>{/if}
						{confirm}
					</Button>{/snippet}
			</AlertDialog.Action>
		</div>
	</AlertDialog.Content>
</AlertDialog.Root>
