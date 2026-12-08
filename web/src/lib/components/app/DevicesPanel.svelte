<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import Info from '@lucide/svelte/icons/info';
	import LockKeyhole from '@lucide/svelte/icons/lock-keyhole';
	import X from '@lucide/svelte/icons/x';
	import Busy from '$lib/components/app/Busy.svelte';
	import DeviceMeter from '$lib/components/app/DeviceMeter.svelte';
	import DeviceRow from '$lib/components/app/DeviceRow.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import Footnote from '$lib/components/app/Footnote.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import * as AlertDialog from '$lib/components/ui/alert-dialog';
	import { Button } from '$lib/components/ui/button';
	import { isFull, withCurrentFirst } from '$lib/app/devices';
	import type { DeviceEntry, DeviceList } from '$lib/app/session.svelte';
	import { WhspProtocol } from '$lib/crypto';
	import { m } from '$lib/paraglide/messages';

	// The account's devices and browsers getting notifications (design/devices.html, W1–W5): the places used of the server's cap,
	// each device with Remove (behind a dialog that says it signs that device out), this browser first and without one, and the
	// footnotes: what's sealed and what the server sees, then the cap. [list] is null while it's read; [onremove] removes one.
	let {
		list,
		currentId,
		now,
		error = null,
		busy = null,
		onremove
	}: {
		list: DeviceList | null;
		currentId: string | null;
		now: number;
		error?: string | null;
		busy?: string | null;
		onremove: (device: DeviceEntry) => Promise<void>;
	} = $props();

	/** Free places drawn as rows: only a few, so a large cap doesn't make a long list of nothing. */
	const FREE_ROWS_UP_TO = 3;

	let confirming = $state<DeviceEntry | null>(null);
	const devices = $derived(list === null ? [] : withCurrentFirst(list.devices, currentId));
	const max = $derived(list?.max ?? null);
	const full = $derived(list !== null && isFull(list.devices.length, max));
	const free = $derived(max === null ? 0 : Math.max(0, max - devices.length));

	function nameOf(device: DeviceEntry): string {
		return device.name ?? m.account_devices_unnamed();
	}

	function confirm() {
		const device = confirming;
		confirming = null;
		if (device !== null) void onremove(device);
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
	<div class="grid gap-4 p-4 sm:p-5" aria-busy={list === null || busy !== null}>
		<h2 class="text-sm font-semibold">{m.account_devices_heading()}</h2>
		<p class="font-sans text-sm leading-relaxed text-fg-muted">
			{max === null ? m.account_devices_explainer_unlimited() : m.account_devices_explainer()}
		</p>
		{#if list === null}
			{#if error === null}<Busy message={m.account_devices_loading()} />{/if}
		{:else}
			<DeviceMeter count={devices.length} {max} />
		{/if}
		<FormAlert message={error} />
		<!-- Only while removing: an empty status line would leave a gap under the meter. -->
		{#if busy !== null}<Busy message={busy} />{/if}
	</div>
	{#if list !== null}
		<ul class="border-t border-hairline" data-testid="device-list">
			{#each devices as device (device.id)}
				<li class="border-t border-hairline first:border-t-0">
					<DeviceRow {device} current={device.id === currentId} {now}>
						{#snippet action()}
							{#if device.id !== currentId}
								<Button
									variant="outline"
									size="sm"
									class="max-sm:-mr-2.5 max-sm:size-10 max-sm:border-transparent max-sm:bg-transparent max-sm:text-fg-muted"
									disabled={busy !== null}
									aria-label={m.account_devices_remove_label({ name: nameOf(device) })}
									onclick={() => (confirming = device)}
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

<AlertDialog.Root open={confirming !== null} onOpenChange={(open) => !open && (confirming = null)}>
	<AlertDialog.Content>
		{#if confirming !== null}
			<AlertDialog.Title class="text-sm font-semibold">
				{m.account_devices_remove_title({ name: nameOf(confirming) })}
			</AlertDialog.Title>
			<AlertDialog.Description class="font-sans text-sm text-fg-muted">
				{m.account_devices_remove_description()}
			</AlertDialog.Description>
			<div class="flex justify-end gap-2">
				<AlertDialog.Cancel>
					{#snippet child({ props })}<Button variant="outline" {...props}>
							{m.account_devices_remove_keep()}
						</Button>{/snippet}
				</AlertDialog.Cancel>
				<AlertDialog.Action onclick={confirm}>
					{#snippet child({ props })}<Button variant="destructive" {...props}>
							{confirming?.kind === 'browser'
								? m.account_devices_remove_confirm_browser()
								: m.account_devices_remove_confirm_device()}
						</Button>{/snippet}
				</AlertDialog.Action>
			</div>
		{/if}
	</AlertDialog.Content>
</AlertDialog.Root>
