<script lang="ts">
	import { onMount, tick } from 'svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import Busy from '$lib/components/app/Busy.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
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
	import { PASSWORD_MIN } from '$lib/app/password';
	import { graphemes } from '$lib/app/text';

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
	let recoveryKey = $state<string | null>(null);
	let heading = $state<HTMLHeadingElement | null>(null);

	onMount(() => {
		if (session.status === 'unlocked') {
			void goto(resolve('/app'), { replaceState: true });
			return;
		}
		api.config().then(
			(loaded) => (config = loaded),
			(caught: unknown) => (configError = errorMessage(caught, 'sign-up'))
		);
	});

	async function submit(event: SubmitEvent) {
		event.preventDefault();
		error = null;
		if (graphemes(password).length < PASSWORD_MIN) {
			error = `Use at least ${PASSWORD_MIN} characters for your password.`;
			return;
		}
		if (config?.turnstile_site_key != null && captchaToken === null) {
			error = 'Finish the human check first.';
			return;
		}
		busy = 'Making your keys on this device…';
		try {
			recoveryKey = await session.signUp(email, password, captchaToken);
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

<svelte:head><title>{recoveryKey === null ? 'Create an account' : 'Save your recovery key'} · whsp</title></svelte:head>

<div class="mx-auto grid max-w-xl gap-6">
	<div class="grid gap-2">
		<p class="text-xs tracking-widest text-phosphor uppercase">
			{recoveryKey === null ? 'New account' : 'Step 2 of 2'}
		</p>
		<h1 bind:this={heading} tabindex="-1" class="text-2xl font-semibold tracking-tight outline-none">
			{recoveryKey === null ? 'Create an account' : 'Save your recovery key'}
		</h1>
	</div>

	{#if recoveryKey !== null}
		<RecoveryKeyStep
			email={session.email ?? email}
			{recoveryKey}
			onconfirmed={() => {
				recoveryKey = null;
				void goto(resolve('/app'));
			}}
		/>
	{:else if configError !== null}
		<FormAlert message={configError} />
	{:else if config === null}
		<Busy message="Asking the server how it signs people up…" />
	{:else if !config.allow_signup}
		<p class="font-sans text-sm text-fg-muted">
			Sign-up is closed on this server. <a class="text-phosphor underline" href={resolve('/app/sign-in')}>Sign in</a> if you
			have an account.
		</p>
	{:else}
		<p class="max-w-prose font-sans text-sm text-fg-muted">
			Your password never leaves this device, so nobody can reset it for you, whsp included. Next you get a recovery key
			for the day you forget it.
		</p>
		<Panel label="sign up" meta="keys made here">
			<form class="grid gap-4" onsubmit={submit} aria-busy={busy !== null} novalidate>
				<div class="grid gap-2">
					<Label for="email">Email</Label>
					<Input
						id="email"
						type="email"
						bind:value={email}
						autocomplete="username"
						required
						spellcheck={false}
						autocapitalize="off"
						disabled={busy !== null}
					/>
				</div>
				<PasswordInput
					id="password"
					label="Password"
					bind:value={password}
					{email}
					strength
					autocomplete="new-password"
					disabled={busy !== null}
				/>
				{#if config.turnstile_site_key !== null}
					<Turnstile
						bind:this={turnstile}
						siteKey={config.turnstile_site_key}
						bind:token={captchaToken}
						bind:failed={captchaFailed}
					/>
					{#if captchaFailed}
						<FormAlert message="The human check couldn’t load. Check your connection, then reload the page." />
					{/if}
				{/if}
				<FormAlert message={error} />
				<div class="flex flex-wrap items-center gap-4">
					<Button type="submit" disabled={busy !== null}>Create account</Button>
					<Busy message={busy} />
				</div>
			</form>
		</Panel>
		<p class="text-sm">
			Have an account? <a class="text-phosphor underline underline-offset-4" href={resolve('/app/sign-in')}>
				Sign in
			</a>
		</p>
	{/if}
</div>
