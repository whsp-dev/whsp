<script lang="ts">
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import Bell from '@lucide/svelte/icons/bell';
	import BellOff from '@lucide/svelte/icons/bell-off';
	import Eye from '@lucide/svelte/icons/eye';
	import EyeOff from '@lucide/svelte/icons/eye-off';
	import Repeat from '@lucide/svelte/icons/repeat';
	import Trash from '@lucide/svelte/icons/trash-2';
	import { untrack } from 'svelte';
	import { goto } from '$app/navigation';
	import { page } from '$app/state';
	import Busy from '$lib/components/app/Busy.svelte';
	import DeviceRow from '$lib/components/app/DeviceRow.svelte';
	import DevicesPanel from '$lib/components/app/DevicesPanel.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import LanguageSwitcher from '$lib/components/app/LanguageSwitcher.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import PlanPanel from '$lib/components/app/PlanPanel.svelte';
	import Notice from '$lib/components/app/Notice.svelte';
	import PasswordInput from '$lib/components/app/PasswordInput.svelte';
	import { Button } from '$lib/components/ui/button';
	import { ApiError } from '$lib/api/client';
	import { isFull, suggestion } from '$lib/app/devices';
	import { limits, serverClock, session, webPush } from '$lib/app/instance';
	import { CONFIRM_EVERY_MS, CONFIRM_FOR_MS } from '$lib/app/plan';
	import { resolve } from '$app/paths';
	import type { DeviceEntry, DeviceList } from '$lib/app/session.svelte';
	import { PushUnavailableError, storedDeviceId } from '$lib/app/webPush.svelte';
	import { errorMessage } from '$lib/app/messages';
	import { signInHref } from '$lib/app/returnTo';
	import { atLeast } from '$lib/app/busy';
	import { m } from '$lib/paraglide/messages';
	import { siteHref } from '$lib/site/href';

	// The signed-in account: notifications in this browser, the account's devices, and deleting the account: the password again (its key proves it to the server, which never sees it), then
	// everything the server holds for the account goes and every device is signed out. What stays, and for how long, is on the
	// site's /delete-account page, which the store listings link.
	let password = $state('');
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);
	let passwordError = $state<string | null>(null);

	$effect(() => {
		if (session.status !== 'unlocked') void goto(signInHref(page.url), { replaceState: true });
	});

	// Back from Stripe (`?upgraded=1`, the payment links' redirect): the plan changes once Stripe tells the server, usually within
	// seconds, so ask again every few seconds for a while, then say it may take longer. The parameter is read once and dropped from
	// the address as the asking starts, so a reload or a bookmark doesn't wait for a payment again. Once Pro is on, a new session token
	// doesn't start the asking over.
	const upgraded = page.url.searchParams.get('upgraded') === '1';
	let confirming = $state<'waiting' | 'done' | 'slow' | null>(null);
	$effect(() => {
		const token = session.status === 'unlocked' ? session.liveToken : null;
		if (token === null || !upgraded || untrack(() => confirming) === 'done') return;
		let stopped = false;
		const started = Date.now();
		untrack(() => {
			confirming = 'waiting';
			if (page.url.searchParams.has('upgraded')) {
				const rest = new URLSearchParams([...page.url.searchParams].filter(([name]) => name !== 'upgraded')).toString();
				void goto(rest === '' ? resolve('/app/account') : resolve(`/app/account?${rest}`), {
					replaceState: true,
					keepFocus: true,
					noScroll: true
				});
			}
		});
		const ask = async () => {
			await limits.refresh(token);
			if (stopped) return;
			if (limits.plan?.plan === 'pro') confirming = 'done';
			else if (Date.now() - started >= CONFIRM_FOR_MS) confirming = 'slow';
			else setTimeout(() => void ask(), CONFIRM_EVERY_MS);
		};
		void ask();
		return () => {
			stopped = true;
		};
	});

	// Notifications in this browser while whsp is closed, and whether they show what messages say (docs/ARCHITECTURE.md, Security
	// model 8): both off until turned on here, and both only for this browser.
	let pushBusy = $state<string | null>(null);
	// Which button the busy line sits beside: turning notifications on or off, or the message content.
	let pushBusyAt = $state<'switch' | 'content'>('switch');
	let pushError = $state<string | null>(null);

	$effect(() => {
		void webPush.refresh().catch(() => undefined);
	});

	// The account's devices (docs/PROTOCOL.md §4, Devices): read when the page opens and after every change here, names opened
	// here. [refused] is a `device_limit` this browser just got: no room, so the notifications panel suggests one to replace.
	let devices = $state<DeviceList | null>(null);
	let devicesError = $state<string | null>(null);
	let refused = $state(false);
	let now = $state(serverClock.now());
	let currentId = $state(storedDeviceId());
	const listed = $derived(devices?.devices.some((d) => d.id === currentId) ?? false);
	// No room for this browser: refused just now, or off with every place taken by others.
	const noRoom = $derived(
		webPush.status === 'off' &&
			(refused || (devices !== null && !listed && isFull(devices.devices.length, devices.max)))
	);
	const suggested = $derived(devices === null ? null : suggestion(devices.devices, currentId));

	async function loadDevices() {
		try {
			devices = await session.devices();
			devicesError = null;
		} catch (caught) {
			devicesError = errorMessage(caught, 'notifications');
		}
		now = serverClock.now();
		currentId = storedDeviceId();
	}

	$effect(() => {
		if (session.status === 'unlocked') void loadDevices();
	});

	/** Turns notifications on; a `device_limit` refusal becomes the no-room suggestion rather than an error. */
	async function enablePush() {
		try {
			await webPush.enable();
			refused = false;
		} catch (caught) {
			if (!(caught instanceof ApiError && caught.code === 'device_limit')) throw caught;
			refused = true;
		}
	}

	const ContentIcon = $derived(webPush.content ? EyeOff : Eye);

	async function changePush(at: 'switch' | 'content', busyMessage: string, change: () => Promise<void>) {
		if (pushBusy !== null) return;
		pushError = null;
		pushBusyAt = at;
		pushBusy = busyMessage;
		try {
			await atLeast(change());
		} catch (caught) {
			pushError =
				caught instanceof PushUnavailableError ? m.account_push_failed() : errorMessage(caught, 'notifications');
		} finally {
			pushBusy = null;
		}
		if (at === 'switch') await loadDevices();
	}

	/** No room: removes [device] (signing it out there) and turns notifications on here in its place. */
	function replace(device: DeviceEntry) {
		void changePush('switch', m.account_push_busy_replace(), async () => {
			await session.removeDevice(device.id);
			await enablePush();
		});
	}

	/**
	 * Removes another device from the list, in the panel's confirm: gives why it was refused, or null once it's gone. With no room
	 * for this browser, notifications then turn on here in its place.
	 */
	async function removeDevice(device: DeviceEntry): Promise<string | null> {
		const retry = noRoom;
		try {
			await atLeast(session.removeDevice(device.id));
		} catch (caught) {
			// One already removed (elsewhere, or expired) is what was asked for.
			if (!(caught instanceof ApiError && caught.code === 'not_found')) return errorMessage(caught, 'notifications');
		}
		if (devices !== null) devices = { ...devices, devices: devices.devices.filter((d) => d.id !== device.id) };
		if (retry) void changePush('switch', m.account_push_busy_enable(), enablePush);
		else void loadDevices();
		return null;
	}

	async function remove(event: SubmitEvent) {
		event.preventDefault();
		// Busy, the button keeps its focus (aria-disabled) but a second press does nothing.
		if (busy !== null) return;
		error = null;
		passwordError = password === '' ? m.app_password_required() : null;
		if (passwordError !== null) return;
		busy = m.account_busy();
		try {
			await atLeast(session.deleteAccount(password));
		} catch (caught) {
			// A wrong password is about the field; anything else, about the form.
			if (caught instanceof ApiError && caught.code === 'invalid_credentials')
				passwordError = errorMessage(caught, 'delete-account');
			else error = errorMessage(caught, 'delete-account');
			password = '';
		} finally {
			busy = null;
		}
	}
</script>

<svelte:head><title>{m.page_title({ page: m.account_title() })}</title></svelte:head>

{#if session.status === 'unlocked'}
	<div class="mx-auto grid max-w-lg gap-6">
		<PageHeading title={m.account_title()}>
			<ParaglideMessage message={m.account_signed_in_as} inputs={{ email: session.email ?? '' }}>
				{#snippet address({ children }: Markup)}<span class="font-mono text-fg" data-testid="account-page-email">
						{@render children?.()}
					</span>{/snippet}
			</ParaglideMessage>
		</PageHeading>

		<!-- A server of one's own sells nothing and has no plans (docs/ARCHITECTURE.md), so a Free account there sees no plan, as in the
		app; Pro (bought before it stopped selling) still shows until it ends. -->
		{#if limits.upgradeMonthlyUrl !== null || limits.plan?.plan === 'pro'}
			<PlanPanel
				status={limits.plan}
				failed={limits.failed}
				monthlyUrl={limits.upgradeMonthlyUrl}
				yearlyUrl={limits.upgradeYearlyUrl}
				pausedCount={limits.paused.length}
				{confirming}
				onretry={() => {
					const token = session.liveToken;
					if (token !== null) void limits.refresh(token);
				}}
			/>
		{/if}
		{#if limits.plan?.admin === true}
			<p class="font-mono text-sm"><a class="link-quiet" href={resolve('/app/admin')}>{m.account_admin_link()}</a></p>
		{/if}

		<Panel
			label={m.account_push_panel()}
			meta={m.account_push_panel_meta()}
			active={webPush.status === 'on'}
			id="notifications"
			data-testid="push-panel"
		>
			<div class="grid gap-4" aria-busy={pushBusy !== null}>
				<h2 class="text-sm font-semibold">{m.account_push_heading()}</h2>
				<p class="font-sans text-sm leading-relaxed text-fg-muted">{m.account_push_explainer()}</p>
				{#if webPush.status === 'unsupported'}
					<p class="font-sans text-sm leading-relaxed text-fg" data-testid="push-status">
						{m.account_push_unsupported()}
					</p>
				{:else if webPush.status === 'blocked'}
					<p class="font-sans text-sm leading-relaxed text-fg" data-testid="push-status">{m.account_push_blocked()}</p>
				{:else if webPush.status === 'on'}
					<p class="font-sans text-sm leading-relaxed text-fg" data-testid="push-status">{m.account_push_on()}</p>
				{/if}
				{#if noRoom}
					<Notice tone="warning" data-testid="push-full">
						{devices?.max == null
							? m.error_device_limit_unsaid()
							: devices.max === 1
								? m.account_push_full_single()
								: m.account_push_full({ max: devices.max })}
					</Notice>
					{#if suggested !== null}
						<Panel
							label={m.account_push_suggest_strip()}
							class="border-t-warning"
							bodyClass="p-0 sm:p-0"
							data-testid="push-suggestion"
						>
							<DeviceRow device={suggested} {now} />
							<div class="flex flex-wrap items-center gap-4 px-4 pb-4 sm:px-5">
								<Button
									class="w-full"
									aria-disabled={pushBusy !== null}
									aria-busy={pushBusy !== null && pushBusyAt === 'switch'}
									onclick={() => replace(suggested)}
								>
									{#if pushBusy !== null && pushBusyAt === 'switch'}<LoaderCircle
											class="motion-safe:animate-spin"
											strokeWidth={1.5}
											aria-hidden="true"
										/>{:else}<Repeat strokeWidth={1.5} aria-hidden="true" />{/if}
									{m.account_push_replace({ name: suggested.name ?? m.account_devices_unnamed() })}
								</Button>
								<Busy message={pushBusyAt === 'switch' ? pushBusy : null} spinner={false} />
							</div>
						</Panel>
						<p class="font-sans text-xs text-fg-quiet">{m.account_push_full_other()}</p>
					{/if}
				{:else if webPush.status === 'off' || webPush.status === 'on'}
					<div class="flex flex-wrap items-center gap-4">
						{#if webPush.status === 'off'}
							<Button
								aria-disabled={pushBusy !== null}
								aria-busy={pushBusy !== null && pushBusyAt === 'switch'}
								onclick={() => changePush('switch', m.account_push_busy_enable(), enablePush)}
							>
								{#if pushBusy !== null && pushBusyAt === 'switch'}<LoaderCircle
										class="motion-safe:animate-spin"
										strokeWidth={1.5}
										aria-hidden="true"
									/>{:else}<Bell strokeWidth={1.5} aria-hidden="true" />{/if}
								{m.account_push_enable()}
							</Button>
						{:else}
							<Button
								variant="outline"
								aria-disabled={pushBusy !== null}
								aria-busy={pushBusy !== null && pushBusyAt === 'switch'}
								onclick={() => changePush('switch', m.account_push_busy_disable(), () => webPush.disable())}
							>
								{#if pushBusy !== null && pushBusyAt === 'switch'}<LoaderCircle
										class="motion-safe:animate-spin"
										strokeWidth={1.5}
										aria-hidden="true"
									/>{:else}<BellOff strokeWidth={1.5} aria-hidden="true" />{/if}
								{m.account_push_disable()}
							</Button>
						{/if}
						<Busy message={pushBusyAt === 'switch' ? pushBusy : null} spinner={false} />
					</div>
				{/if}
				{#if webPush.status === 'on'}
					<div class="grid gap-3 border-t border-dashed border-hairline pt-4" data-testid="push-content">
						<h3 class="text-sm font-semibold">{m.account_push_content_heading()}</h3>
						<p class="font-sans text-sm leading-relaxed text-fg-muted">{m.account_push_content_explainer()}</p>
						<p class="font-sans text-sm leading-relaxed text-fg-muted">{m.account_push_content_risk()}</p>
						<p class="font-sans text-sm leading-relaxed text-fg" data-testid="push-content-status">
							{webPush.content ? m.account_push_content_on() : m.account_push_content_off()}
						</p>
						<div class="flex flex-wrap items-center gap-4">
							<Button
								variant="outline"
								aria-disabled={pushBusy !== null}
								aria-busy={pushBusy !== null && pushBusyAt === 'content'}
								onclick={() =>
									changePush('content', m.account_push_busy_content(), () => webPush.setContent(!webPush.content))}
							>
								{#if pushBusy !== null && pushBusyAt === 'content'}<LoaderCircle
										class="motion-safe:animate-spin"
										strokeWidth={1.5}
										aria-hidden="true"
									/>{:else}<ContentIcon strokeWidth={1.5} aria-hidden="true" />{/if}
								{webPush.content ? m.account_push_content_disable() : m.account_push_content_enable()}
							</Button>
							<Busy message={pushBusyAt === 'content' ? pushBusy : null} spinner={false} />
						</div>
					</div>
				{/if}
				<FormAlert message={pushError} />
			</div>
		</Panel>

		<DevicesPanel list={devices} {currentId} {now} error={devicesError} onremove={removeDevice} />

		<Panel
			label={m.account_language_panel()}
			meta={m.account_language_panel_meta()}
			active={false}
			id="language"
			data-testid="language-panel"
		>
			<div class="grid gap-4">
				<h2 class="text-sm font-semibold">{m.account_language_heading()}</h2>
				<p class="font-sans text-sm leading-relaxed text-fg-muted">{m.account_language_explainer()}</p>
				<LanguageSwitcher id="account-language" />
			</div>
		</Panel>

		<Panel label={m.account_delete_panel()} meta={m.account_delete_panel_meta()} active={false}>
			<form class="grid gap-4" onsubmit={remove} aria-busy={busy !== null} novalidate>
				<h2 class="text-sm font-semibold">{m.account_delete_heading()}</h2>
				<p class="font-sans text-sm leading-relaxed text-fg-muted">
					{m.account_delete_explainer()}
				</p>
				<p class="font-sans text-sm leading-relaxed text-fg-muted">
					<ParaglideMessage message={m.account_delete_backups} inputs={{ host: 'whsp.dev' }}>
						{#snippet link({ children }: Markup)}<a class="link-quiet" href={siteHref('/delete-account')}>
								{@render children?.()}
							</a>{/snippet}
					</ParaglideMessage>
				</p>
				{#if limits.plan?.plan === 'pro' && limits.plan.renews}
					<!-- The server can't cancel a subscription (it holds no Stripe key): the person cancels it where they manage it. -->
					<Notice tone="warning" data-testid="delete-subscription-warning">
						<ParaglideMessage message={m.account_delete_subscription} inputs={{ host: 'link.com' }}>
							{#snippet link({ children }: Markup)}<a
									class="link-quiet"
									href="https://link.com"
									target="_blank"
									rel="noopener noreferrer"
								>
									{@render children?.()}
								</a>{/snippet}
						</ParaglideMessage>
					</Notice>
				{/if}
				<PasswordInput
					id="delete-password"
					label={m.account_password_label()}
					bind:value={password}
					disabled={busy !== null}
					error={passwordError}
				/>
				<FormAlert message={error} />
				<div class="flex flex-wrap items-center gap-4">
					<Button type="submit" variant="destructive" aria-disabled={busy !== null} aria-busy={busy !== null}>
						{#if busy !== null}<LoaderCircle
								class="motion-safe:animate-spin"
								strokeWidth={1.5}
								aria-hidden="true"
							/>{:else}<Trash strokeWidth={1.5} aria-hidden="true" />{/if}
						{m.account_delete_submit()}
					</Button>
					<Busy message={busy} spinner={false} />
				</div>
			</form>
		</Panel>
	</div>
{:else}
	<h1 class="sr-only">{m.account_title()}</h1>
	<Busy message={m.account_opening_sign_in()} />
{/if}
