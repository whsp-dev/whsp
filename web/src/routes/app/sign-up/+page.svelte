<script lang="ts">
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import UserPlus from '@lucide/svelte/icons/user-plus';
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import { onMount, tick } from 'svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import Busy from '$lib/components/app/Busy.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import FieldHint from '$lib/components/app/FieldHint.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import PasswordInput from '$lib/components/app/PasswordInput.svelte';
	import RecoveryKeyStep from '$lib/components/app/RecoveryKeyStep.svelte';
	import Turnstile from '$lib/components/app/Turnstile.svelte';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import type { ServerConfig } from '$lib/api/client';
	import { api, session } from '$lib/app/instance';
	import { errorMessage } from '$lib/app/messages';
	import { returnTo } from '$lib/app/returnTo';
	import { PASSWORD_MIN } from '$lib/app/password';
	import { graphemes } from '$lib/app/text';
	import { atLeast } from '$lib/app/busy';
	import { m } from '$lib/paraglide/messages';

	// Sign up: the keys are made here, the server gets the account's verifiers and the encrypted, empty vault, and the recovery key
	// is shown once before the app opens.
	let config = $state<ServerConfig | null>(null);
	let configError = $state<string | null>(null);
	let email = $state('');
	let password = $state('');
	let captchaToken = $state<string | null>(null);
	let captchaFailed = $state(false);
	let turnstile = $state<{ reset: () => void } | undefined>();
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);
	let emailError = $state<string | null>(null);
	let passwordError = $state<string | null>(null);
	let recoveryKey = $state<string | null>(null);
	let heading = $state<HTMLHeadingElement | null>(null);
	// With a human check on this server, the form can't be sent until it has passed (and again after a pass expires).
	const awaitingCheck = $derived(config?.turnstile_site_key != null && captchaToken === null);
	// Where finishing here leads: a `whsp login` waiting for approval, or the app page that sent the visitor to sign in.
	const back = returnTo(page.url);

	onMount(() => {
		if (session.status === 'unlocked') {
			void goto(back.next, { replaceState: true });
			return;
		}
		api.config().then(
			(loaded) => (config = loaded),
			(caught: unknown) => (configError = errorMessage(caught, 'sign-up'))
		);
	});

	async function submit(event: SubmitEvent) {
		event.preventDefault();
		// Busy, the button keeps its focus (aria-disabled) but a second press does nothing.
		if (busy !== null) return;
		error = null;
		// Each problem with what was typed goes under its own field.
		emailError = email.trim() === '' ? m.app_email_required() : null;
		passwordError = graphemes(password).length < PASSWORD_MIN ? m.app_password_too_short({ min: PASSWORD_MIN }) : null;
		if (emailError !== null || passwordError !== null || awaitingCheck) return;
		busy = m.signup_busy();
		try {
			recoveryKey = await atLeast(session.signUp(email, password, captchaToken));
			password = '';
			await tick();
			heading?.focus();
		} catch (caught) {
			error = errorMessage(caught, 'sign-up');
			turnstile?.reset();
		} finally {
			busy = null;
		}
	}
</script>

<!-- The lead under the heading: what the page says about itself, once it knows (nothing while it loads or fails to). -->
{#snippet lead()}
	{#if recoveryKey !== null}
		{m.app_recovery_key_intro()}
	{:else if config?.allow_signup === false}
		<ParaglideMessage message={m.signup_closed} inputs={{}}>
			{#snippet link({ children }: Markup)}<a class="link-quiet" href={resolve(`/app/sign-in${back.carry}`)}>
					{@render children?.()}
				</a>{/snippet}
		</ParaglideMessage>
	{:else}
		{m.signup_intro()}
	{/if}
{/snippet}

<svelte:head>
	<title>{m.page_title({ page: recoveryKey === null ? m.signup_heading() : m.signup_heading_saved() })}</title>
</svelte:head>

<div class="mx-auto grid max-w-lg">
	<div class="grid gap-6">
		<PageHeading
			title={recoveryKey === null ? m.signup_heading() : m.signup_heading_saved()}
			bind:heading
			children={recoveryKey !== null || (configError === null && config !== null) ? lead : undefined}
		/>

		{#if recoveryKey !== null}
			<RecoveryKeyStep
				email={session.email ?? email}
				{recoveryKey}
				onconfirmed={() => {
					recoveryKey = null;
					void goto(back.next);
				}}
			/>
		{:else if configError !== null}
			<FormAlert message={configError} />
		{:else if config === null}
			<Busy message={m.signup_loading_config()} />
		{:else if config.allow_signup}
			<Panel label={m.signup_panel()} meta={m.signup_panel_meta()}>
				<form class="grid gap-4" onsubmit={submit} aria-busy={busy !== null} novalidate>
					<div class="grid gap-2">
						<Label for="email">{m.signup_email_label()}</Label>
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
					<PasswordInput
						id="password"
						label={m.signup_password_label()}
						bind:value={password}
						{email}
						strength
						autocomplete="new-password"
						disabled={busy !== null}
						error={passwordError}
					/>
					{#if config.turnstile_site_key !== null}
						<Turnstile
							bind:this={turnstile}
							siteKey={config.turnstile_site_key}
							bind:token={captchaToken}
							bind:failed={captchaFailed}
						/>
						{#if captchaFailed}
							<FormAlert message={m.signup_captcha_failed()} />
						{/if}
					{/if}
					<FormAlert message={error} />
					<div class="flex flex-wrap items-center gap-4">
						<Button
							type="submit"
							disabled={awaitingCheck}
							aria-disabled={busy !== null}
							aria-busy={busy !== null}
							aria-describedby={awaitingCheck && !captchaFailed ? 'check-hint' : undefined}
						>
							{#if busy !== null}<LoaderCircle
									class="motion-safe:animate-spin"
									strokeWidth={1.5}
									aria-hidden="true"
								/>{:else}<UserPlus strokeWidth={1.5} aria-hidden="true" />{/if}
							{m.signup_submit()}
						</Button>
						<Busy message={busy} spinner={false} />
						{#if awaitingCheck && !captchaFailed && busy === null}
							<FieldHint id="check-hint">{m.signup_captcha_hint()}</FieldHint>
						{/if}
					</div>
				</form>
			</Panel>
			<p class="text-sm text-fg-muted">
				<ParaglideMessage message={m.signup_have_account} inputs={{}}>
					{#snippet link({ children }: Markup)}<a class="link-quiet" href={resolve(`/app/sign-in${back.carry}`)}>
							{@render children?.()}
						</a>{/snippet}
				</ParaglideMessage>
			</p>
		{/if}
	</div>
</div>
