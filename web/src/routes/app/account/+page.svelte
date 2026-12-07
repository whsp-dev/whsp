<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import Bell from '@lucide/svelte/icons/bell';
	import BellOff from '@lucide/svelte/icons/bell-off';
	import Eye from '@lucide/svelte/icons/eye';
	import EyeOff from '@lucide/svelte/icons/eye-off';
	import Trash from '@lucide/svelte/icons/trash-2';
	import { goto } from '$app/navigation';
	import { page } from '$app/state';
	import Busy from '$lib/components/app/Busy.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import LanguageSwitcher from '$lib/components/app/LanguageSwitcher.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import PasswordInput from '$lib/components/app/PasswordInput.svelte';
	import { Button } from '$lib/components/ui/button';
	import { session, webPush } from '$lib/app/instance';
	import { PushUnavailableError } from '$lib/app/webPush.svelte';
	import { errorMessage } from '$lib/app/messages';
	import { signInHref } from '$lib/app/returnTo';
	import { atLeast } from '$lib/app/busy';
	import { m } from '$lib/paraglide/messages';
	import { siteHref } from '$lib/site/href';

	// The signed-in account: notifications in this browser, and deleting the account: the password again (its key proves it to the server, which never sees it), then
	// everything the server holds for the account goes and every device is signed out. What stays, and for how long, is on the
	// site's /delete-account page, which the store listings link.
	let password = $state('');
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);

	$effect(() => {
		if (session.status !== 'unlocked') void goto(signInHref(page.url), { replaceState: true });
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

	async function changePush(at: 'switch' | 'content', busyMessage: string, change: () => Promise<void>) {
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
	}

	async function remove(event: SubmitEvent) {
		event.preventDefault();
		error = null;
		busy = m.account_busy();
		try {
			await atLeast(session.deleteAccount(password));
		} catch (caught) {
			error = errorMessage(caught, 'delete-account');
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
				{#if webPush.status === 'off' || webPush.status === 'on'}
					<div class="flex flex-wrap items-center gap-4">
						{#if webPush.status === 'off'}
							<Button
								disabled={pushBusy !== null}
								onclick={() => changePush('switch', m.account_push_busy_enable(), () => webPush.enable())}
							>
								<Bell strokeWidth={1.5} aria-hidden="true" />
								{m.account_push_enable()}
							</Button>
						{:else}
							<Button
								variant="outline"
								disabled={pushBusy !== null}
								onclick={() => changePush('switch', m.account_push_busy_disable(), () => webPush.disable())}
							>
								<BellOff strokeWidth={1.5} aria-hidden="true" />
								{m.account_push_disable()}
							</Button>
						{/if}
						<Busy message={pushBusyAt === 'switch' ? pushBusy : null} />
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
								disabled={pushBusy !== null}
								onclick={() =>
									changePush('content', m.account_push_busy_content(), () => webPush.setContent(!webPush.content))}
							>
								{#if webPush.content}
									<EyeOff strokeWidth={1.5} aria-hidden="true" />
									{m.account_push_content_disable()}
								{:else}
									<Eye strokeWidth={1.5} aria-hidden="true" />
									{m.account_push_content_enable()}
								{/if}
							</Button>
							<Busy message={pushBusyAt === 'content' ? pushBusy : null} />
						</div>
					</div>
				{/if}
				<FormAlert message={pushError} />
			</div>
		</Panel>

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
			<form class="grid gap-4" onsubmit={remove} aria-busy={busy !== null}>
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
				<PasswordInput
					id="delete-password"
					label={m.account_password_label()}
					bind:value={password}
					disabled={busy !== null}
				/>
				<FormAlert message={error} />
				<div class="flex flex-wrap items-center gap-4">
					<Button type="submit" variant="destructive" disabled={busy !== null}>
						<Trash strokeWidth={1.5} aria-hidden="true" />
						{m.account_delete_submit()}
					</Button>
					<Busy message={busy} />
				</div>
			</form>
		</Panel>
	</div>
{:else}
	<h1 class="sr-only">{m.account_title()}</h1>
	<Busy message={m.account_opening_sign_in()} />
{/if}
