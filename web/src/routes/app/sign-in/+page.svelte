<script lang="ts">
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import LockOpen from '@lucide/svelte/icons/lock-open';
	import LogIn from '@lucide/svelte/icons/log-in';
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import Busy from '$lib/components/app/Busy.svelte';
	import FieldHint from '$lib/components/app/FieldHint.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import PasswordInput from '$lib/components/app/PasswordInput.svelte';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { session } from '$lib/app/instance';
	import { errorMessage } from '$lib/app/messages';
	import { returnTo } from '$lib/app/returnTo';
	import { atLeast } from '$lib/app/busy';
	import { m } from '$lib/paraglide/messages';

	// Sign in, or, with the email remembered from an earlier load, unlock: the keys never outlive the tab, so a reload asks for the
	// password again.
	const locked = $derived(session.status === 'locked' && session.email !== null);
	// Where the vault opening leads: a `whsp login` waiting for approval, or the app page that sent the visitor here.
	const back = returnTo(page.url);
	let email = $state('');
	let password = $state('');
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);
	let emailError = $state<string | null>(null);
	let passwordError = $state<string | null>(null);

	$effect(() => {
		if (session.status === 'unlocked') void goto(back.next, { replaceState: true });
	});

	const SubmitIcon = $derived(locked ? LockOpen : LogIn);

	async function submit(event: SubmitEvent) {
		event.preventDefault();
		// Busy, the button keeps its focus (aria-disabled) but a second press does nothing.
		if (busy !== null) return;
		error = null;
		// Each missing field is asked for under itself.
		emailError = !locked && email.trim() === '' ? m.app_email_required() : null;
		passwordError = password === '' ? m.app_password_required() : null;
		if (emailError !== null || passwordError !== null) return;
		busy = m.signin_busy();
		try {
			await atLeast(session.signIn(locked ? (session.email ?? '') : email, password));
		} catch (caught) {
			error = errorMessage(caught, 'sign-in');
			password = '';
		} finally {
			busy = null;
		}
	}
</script>

<svelte:head><title>{m.page_title({ page: locked ? m.signin_title_unlock() : m.signin_title() })}</title></svelte:head>

<div class="mx-auto grid max-w-lg">
	<div class="grid gap-6">
		<PageHeading title={locked ? m.signin_heading_unlock() : m.signin_heading()}>
			{#if session.deleted}
				<span data-testid="account-deleted">{m.signin_account_deleted()}</span>
			{:else if locked}
				<ParaglideMessage message={m.signin_locked_intro} inputs={{ email: session.email ?? '' }}>
					{#snippet address({ children }: Markup)}<span class="font-mono text-fg" data-testid="locked-email">
							{@render children?.()}
						</span>{/snippet}
				</ParaglideMessage>
			{:else}
				{m.signin_intro()}
			{/if}
		</PageHeading>

		{#if back.pairing !== null}
			<p class="border-l-2 border-phosphor pl-3 font-sans text-sm text-fg-muted" data-testid="pairing-waiting">
				<ParaglideMessage message={m.signin_pairing_waiting} inputs={{ code: back.pairing.code ?? 'whsp login' }}>
					{#snippet code({ children }: Markup)}<span class="font-mono text-fg">{@render children?.()}</span>{/snippet}
				</ParaglideMessage>
			</p>
		{/if}

		{#if session.expired}
			<FormAlert message={m.signin_session_expired()} />
		{/if}

		<Panel label={locked ? m.signin_panel_unlock() : m.signin_panel()} meta="pbkdf2 · 600k">
			<form class="grid gap-4" onsubmit={submit} aria-busy={busy !== null} novalidate>
				{#if !locked}
					<div class="grid gap-2">
						<Label for="email">{m.signin_email_label()}</Label>
						<Input
							id="email"
							type="email"
							bind:value={email}
							autocomplete="username"
							required
							spellcheck={false}
							autocapitalize="off"
							disabled={busy !== null}
							aria-invalid={emailError !== null}
							aria-describedby={emailError !== null ? 'email-error' : undefined}
						/>
						{#if emailError !== null}
							<FieldHint id="email-error" danger class="-mt-0.5">{emailError}</FieldHint>
						{/if}
					</div>
				{/if}
				<PasswordInput
					id="password"
					label={m.signin_password_label()}
					bind:value={password}
					disabled={busy !== null}
					error={passwordError}
				/>
				<FormAlert message={error} />
				<div class="flex flex-wrap items-center gap-4">
					<Button type="submit" aria-disabled={busy !== null} aria-busy={busy !== null}>
						{#if busy !== null}<LoaderCircle
								class="motion-safe:animate-spin"
								strokeWidth={1.5}
								aria-hidden="true"
							/>{:else}<SubmitIcon strokeWidth={1.5} aria-hidden="true" />{/if}
						{locked ? m.signin_submit_unlock() : m.signin_submit()}
					</Button>
					<Busy message={busy} spinner={false} />
				</div>
			</form>
		</Panel>

		<nav
			aria-label={m.signin_other_ways_label()}
			class="flex flex-wrap justify-between gap-x-6 gap-y-2 text-sm text-fg-muted"
		>
			{#if locked}
				<p>
					<ParaglideMessage message={m.signin_switch_account} inputs={{}}>
						{#snippet action({ children }: Markup)}<button
								type="button"
								class="link-quiet"
								onclick={() => session.forgetEmail()}
							>
								{@render children?.()}
							</button>{/snippet}
					</ParaglideMessage>
				</p>
			{:else}
				<p>
					<ParaglideMessage message={m.signin_no_account} inputs={{}}>
						{#snippet link({ children }: Markup)}<a class="link-quiet" href={resolve(`/app/sign-up${back.carry}`)}>
								{@render children?.()}
							</a>{/snippet}
					</ParaglideMessage>
				</p>
			{/if}
			<a class="link-quiet" href={resolve(`/app/recover${back.carry}`)}>{m.signin_forgot()}</a>
		</nav>
	</div>
</div>
