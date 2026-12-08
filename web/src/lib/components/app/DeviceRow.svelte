<script lang="ts">
	import Globe from '@lucide/svelte/icons/globe';
	import MonitorSmartphone from '@lucide/svelte/icons/monitor-smartphone';
	import type { Snippet } from 'svelte';
	import Tag from '$lib/components/site/Tag.svelte';
	import { activity } from '$lib/app/devices';
	import type { DeviceEntry } from '$lib/app/session.svelte';
	import { dateLocale } from '$lib/i18n';
	import { m } from '$lib/paraglide/messages';
	import { cn } from '$lib/utils';

	// One of the account's devices (design/devices.html): a glyph for a device or a browser, its name (opened here; "Unnamed device"
	// when it has none), then two lines: device or browser and when it was added, then when it was last active by the server's
	// clock [now]. This browser ([current]) is tagged and its glyph lit; one inactive for two weeks reads idle, with when the server
	// deletes it. [action] sits at the end: Remove, or nothing.
	let {
		device,
		current = false,
		now,
		action
	}: { device: DeviceEntry; current?: boolean; now: number; action?: Snippet } = $props();

	const Glyph = $derived(device.kind === 'browser' ? Globe : MonitorSmartphone);
	const active = $derived(activity(device, now));
	const idle = $derived(active.kind === 'inactive');

	function day(ms: number, withYear: boolean): string {
		return new Date(ms).toLocaleDateString(dateLocale(), {
			day: 'numeric',
			month: 'short',
			...(withYear ? { year: 'numeric' } : {})
		});
	}

	function activeText(): string {
		switch (active.kind) {
			case 'now':
				return m.account_devices_active_now();
			case 'hours':
				return m.account_devices_active_hours({ hours: active.hours });
			case 'yesterday':
				return m.account_devices_active_yesterday();
			case 'days':
				return m.account_devices_active_days({ days: active.days });
			case 'inactive':
				return m.account_devices_inactive({ days: active.days, date: day(active.goesAtMs, false) });
		}
	}
</script>

<div class="flex items-center gap-3 px-4 py-3 sm:px-5" data-testid="device-row" data-device-id={device.id}>
	<span
		class={cn(
			'grid size-9 shrink-0 place-items-center self-start border',
			current
				? 'border-phosphor/40 bg-phosphor-muted text-phosphor'
				: idle
					? 'border-dashed border-hairline-strong text-fg-muted'
					: 'border-hairline bg-elevated text-fg-muted'
		)}
	>
		<Glyph class="size-4" strokeWidth={1.5} aria-hidden="true" />
	</span>
	<div class="grid min-w-0 flex-1 gap-0.5">
		<p class="flex flex-wrap items-center gap-2 font-sans text-[0.9375rem] leading-5 text-fg">
			<span class="min-w-0 break-words" data-testid="device-name">{device.name ?? m.account_devices_unnamed()}</span>
			{#if current}<Tag tone="now">{m.account_devices_this_browser()}</Tag>{/if}
		</p>
		<p class="text-xs text-fg-muted">
			{device.kind === 'browser'
				? m.account_devices_added_browser({ date: day(device.createdAtMs, true) })
				: m.account_devices_added_device({ date: day(device.createdAtMs, true) })}
		</p>
		<p class={cn('text-xs', idle ? 'text-warning' : 'text-fg-muted')} data-testid="device-active">{activeText()}</p>
	</div>
	{@render action?.()}
</div>
