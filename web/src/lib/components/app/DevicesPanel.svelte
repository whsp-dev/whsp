<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import Info from '@lucide/svelte/icons/info';
	import LockKeyhole from '@lucide/svelte/icons/lock-keyhole';
	import X from '@lucide/svelte/icons/x';
	import Busy from '$lib/components/app/Busy.svelte';
	import ConfirmDialog from '$lib/components/app/ConfirmDialog.svelte';
	import DeviceMeter from '$lib/components/app/DeviceMeter.svelte';
	import DeviceRow from '$lib/components/app/DeviceRow.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import Footnote from '$lib/components/app/Footnote.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import { tick } from 'svelte';
	import { Button } from '$lib/components/ui/button';
	import { isFull, withCurrentFirst } from '$lib/app/devices';
	import { inPlaceOf } from '$lib/app/focus';
	import type { DeviceEntry, DeviceList } from '$lib/app/session.svelte';
	import { WhspProtocol } from '$lib/crypto';
	import { m } from '$lib/paraglide/messages';

	// The account's devices and browsers getting notifications (design/devices.html, W1–W5): the places used of the server's cap,
	// each device with Remove (behind a dialog that says it signs that device out), this browser first and without one, and the
	// footnotes: what's sealed and what the server sees, then the cap. [list] is null while it's read; [onremove] removes one,
	// resolving once it's removed (the confirm then closes and the row goes) or giving why it was refused, which the confirm shows.
	let {
		list,
		currentId,
		now,
		error = null,
		onremove
	}: {
		list: DeviceList | null;
		currentId: string | null;
		now: number;
		error?: string | null;
		onremove: (device: DeviceEntry) => Promise<string | null>;
	} = $props();

	/** Free places drawn as rows: only a few, so a large cap doesn't make a long list of nothing. */
	const FREE_ROWS_UP_TO = 3;

	let confirming = $state<DeviceEntry | null>(null);
	let removing = $state(false);
	let removeError = $state<string | null>(null);
	/** The device just removed, kept in the list until the confirm has closed: the row stays as it is until then. */
	let held = $state<{ device: DeviceEntry; index: number } | null>(null);
	/** The device the confirm last asked about, kept while it closes. */
	let asked = $state<DeviceEntry | null>(null);
	let rows = $state<Record<string, HTMLElement | null | undefined>>({});
	let heading = $state<HTMLHeadingElement | null>(null);
	const listed = $derived(list === null ? [] : withCurrentFirst(list.devices, currentId));
	const devices = $derived(
		held === null || listed.some((d) => d.id === held?.device.id)
			? listed
			: [...listed.slice(0, held.index), held.device, ...listed.slice(held.index)]
	);
	const max = $derived(list?.max ?? null);
	const full = $derived(list !== null && isFull(list.devices.length, max));
	const free = $derived(max === null ? 0 : Math.max(0, max - devices.length));

	function nameOf(device: DeviceEntry): string {
		return device.name ?? m.account_devices_unnamed();
	}

	// A device that leaves the list while its confirm is open (removed elsewhere) closes it: there's nothing to remove.
	$effect(() => {
		const device = confirming;
		if (device !== null && !removing && held === null && !listed.some((d) => d.id === device.id)) confirming = null;
	});

	function ask(device: DeviceEntry) {
		removeError = null;
		asked = device;
		confirming = device;
	}

	async function confirm() {
		const device = confirming;
		if (device === null || removing) return;
		removing = true;
		removeError = null;
		held = {
			device,
			index: Math.max(
				0,
				devices.findIndex((d) => d.id === device.id)
			)
		};
		try {
			removeError = await onremove(device);
		} finally {
			removing = false;
		}
		if (removeError !== null) {
			held = null;
			return;
		}
		confirming = null;
	}

	/** The confirm has closed: the row goes, and focus moves to the device that took its place, else the heading. */
	async function removed(): Promise<void> {
		const index = held?.index ?? null;
		held = null;
		if (index === null) return;
		await tick();
		const next = inPlaceOf(devices, index);
		((next === undefined ? null : rows[next.id]) ?? heading)?.focus();
	}
</script>

<Panel
	label={m.account_devices_panel()}
	meta={m.account_devices_panel_meta()}
	metaIcon={LockKeyhole}
	active={list !== null && !full}
	class={full ? 'border-t-warning' : undefined}
	bodyClass="p-0 sm:p-0"
	id="devices"
	data-testid="devices-panel"
>
	<div class="grid gap-4 p-4 sm:p-5" aria-busy={list === null}>
		<h2 bind:this={heading} tabindex="-1" class="text-sm font-semibold outline-none">{m.account_devices_heading()}</h2>
		<p class="font-sans text-sm leading-relaxed text-fg-muted">
			{max === null ? m.account_devices_explainer_unlimited() : m.account_devices_explainer()}
		</p>
		{#if list === null}
			{#if error === null}<Busy message={m.account_devices_loading()} />{/if}
		{:else}
			<DeviceMeter count={devices.length} {max} />
		{/if}
		<FormAlert message={error} />
	</div>
	{#if list !== null}
		<ul class="border-t border-hairline" data-testid="device-list">
			{#each devices as device (device.id)}
				<li
					bind:this={rows[device.id]}
					tabindex="-1"
					class="border-t border-hairline outline-none first:border-t-0 focus-visible:ring-1 focus-visible:ring-phosphor focus-visible:ring-inset"
				>
					<DeviceRow {device} current={device.id === currentId} {now}>
						{#snippet action()}
							{#if device.id !== currentId}
								<Button
									variant="outline"
									size="sm"
									class="max-sm:-mr-2.5 max-sm:size-10 max-sm:border-transparent max-sm:bg-transparent max-sm:text-fg-muted"
									aria-label={m.account_devices_remove_label({ name: nameOf(device) })}
									onclick={() => ask(device)}
								>
									<X class="size-4.5 sm:hidden" strokeWidth={1.5} aria-hidden="true" />
									<span class="max-sm:hidden">{m.account_devices_remove()}</span>
								</Button>
							{/if}
						{/snippet}
					</DeviceRow>
				</li>
			{/each}
			{#if free <= FREE_ROWS_UP_TO}
				{#each { length: free }, i (i)}
					<li
						class="flex items-center gap-3 border-t border-dashed border-hairline px-4 py-3 font-sans text-[0.8125rem] leading-[1.125rem] text-fg-quiet first:border-t-0 sm:px-5"
					>
						<span class="size-9 shrink-0 border border-dashed border-hairline-strong" aria-hidden="true"></span>
						{m.account_devices_free_slot()}
					</li>
				{/each}
			{/if}
		</ul>
	{/if}
	{#snippet footer()}
		<div class="grid gap-3 px-4 py-3 sm:px-5">
			<Footnote icon={LockKeyhole} class="border-t-0 pt-0">
				<span class="grid gap-1.5">
					<span>
						<ParaglideMessage message={m.account_devices_sealed_note} inputs={{}}>
							{#snippet strong({ children }: Markup)}<b class="font-semibold text-fg-muted">
									{@render children?.()}
								</b>{/snippet}
						</ParaglideMessage>
					</span>
					<span>
						<ParaglideMessage message={m.account_devices_server_note} inputs={{}}>
							{#snippet strong({ children }: Markup)}<b class="font-semibold text-fg-muted">
									{@render children?.()}
								</b>{/snippet}
						</ParaglideMessage>
					</span>
				</span>
			</Footnote>
			<Footnote icon={Info} class="border-t-0 pt-0">
				{#if max === null}
					<ParaglideMessage
						message={m.account_devices_limit_note_unlimited}
						inputs={{ command: 'whsp login', days: WhspProtocol.DEVICE_INACTIVE_DAYS }}
					>
						{#snippet code({ children }: Markup)}<code class="font-mono">{@render children?.()}</code>{/snippet}
					</ParaglideMessage>
				{:else}
					<ParaglideMessage
						message={m.account_devices_limit_note}
						inputs={{ max, command: 'whsp login', days: WhspProtocol.DEVICE_INACTIVE_DAYS }}
					>
						{#snippet code({ children }: Markup)}<code class="font-mono">{@render children?.()}</code>{/snippet}
					</ParaglideMessage>
				{/if}
			</Footnote>
		</div>
	{/snippet}
</Panel>

<!-- Its words stay those of the device asked about while it fades out. -->
<ConfirmDialog
	bind:open={
		() => confirming !== null,
		(open) => {
			if (!open) confirming = null;
		}
	}
	title={m.account_devices_remove_title({ name: asked === null ? '' : nameOf(asked) })}
	description={m.account_devices_remove_description()}
	keep={m.account_devices_remove_keep()}
	icon={X}
	confirm={asked?.kind === 'browser'
		? m.account_devices_remove_confirm_browser()
		: m.account_devices_remove_confirm_device()}
	busy={removing}
	error={removeError}
	onconfirm={confirm}
	ondone={() => void removed()}
/>
