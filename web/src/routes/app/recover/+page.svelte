<script lang="ts">
	import KeyRound from '@lucide/svelte/icons/key-round';
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import Lock from '@lucide/svelte/icons/lock';
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import { tick } from 'svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import Busy from '$lib/components/app/Busy.svelte';
	import FieldHint from '$lib/components/app/FieldHint.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import PasswordInput from '$lib/components/app/PasswordInput.svelte';
	import RecoveryKeyStep from '$lib/components/app/RecoveryKeyStep.svelte';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { session } from '$lib/app/instance';
	import { errorMessage } from '$lib/app/messages';
	import { returnTo } from '$lib/app/returnTo';
	import { PASSWORD_MIN } from '$lib/app/password';
	import { graphemes } from '$lib/app/text';
	import type { RecoveryTicket } from '$lib/app/session.svelte';
	import { atLeast } from '$lib/app/busy';
	import { m } from '$lib/paraglide/messages';

	// Recovery in three steps: the recovery key opens the vault here; a new password and a new recovery key replace the old ones on
	// the server (every other device is signed out); the new recovery key is shown once.
	type Step = 'key' | 'password' | 'saved';
	let step = $state<Step>('key');
	let email = $state(session.email ?? '');
	let recoveryKey = $state('');
	let password = $state('');
	let ticket = $state.raw<RecoveryTicket | null>(null);
	let newRecoveryKey = $state('');
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);
	let passwordError = $state<string | null>(null);
	let emailError = $state<string | null>(null);
	let keyError = $state<string | null>(null);
	let heading = $state<HTMLHeadingElement | null>(null);
	// Where finishing here leads: a `whsp login` waiting for approval, or the app page that sent the visitor to sign in.
	const back = returnTo(page.url);

	const titles: Record<Step, () => string> = {
		key: m.recover_heading_key,
		password: m.recover_heading_password,
		saved: m.recover_heading_saved
	};
	const stepNumbers: Record<Step, number> = { key: 1, password: 2, saved: 3 };

	async function go(next: Step) {
		step = next;
		await tick();
		heading?.focus();
	}

	async function checkKey(event: SubmitEvent) {
		event.preventDefault();
		// Busy, the button keeps its focus (aria-disabled) but a second press does nothing.
		if (busy !== null) return;
		error = null;
		// Each missing field is asked for under itself.
		emailError = email.trim() === '' ? m.app_email_required() : null;
		keyError = recoveryKey.trim() === '' ? m.app_recovery_key_required() : null;
		if (emailError !== null || keyError !== null) return;
		busy = m.recover_busy_key();
		try {
			ticket = await atLeast(session.startRecovery(email, recoveryKey));
			recoveryKey = '';
			await go('password');
		} catch (caught) {
			error = errorMessage(caught, 'recover');
		} finally {
			busy = null;
		}
	}

	async function setPassword(event: SubmitEvent) {
		event.preventDefault();
		if (busy !== null) return;
		error = null;
		passwordError = null;
		if (ticket === null) return;
		if (graphemes(password).length < PASSWORD_MIN) {
			passwordError = m.app_password_too_short({ min: PASSWORD_MIN });
			return;
		}
		busy = m.recover_busy_password();
		try {
			newRecoveryKey = await atLeast(session.finishRecovery(ticket, password));
			ticket.vaultDataKey.fill(0);
			ticket = null;
			password = '';
			await go('saved');
		} catch (caught) {
			error = errorMessage(caught, 'recover');
		} finally {
			busy = null;
		}
	}
</script>

<!-- The lead under the heading, for each step. -->
{#snippet lead()}
	{#if step === 'key'}
		<ParaglideMessage message={m.recover_key_intro} inputs={{ key: 'whsp_rec_…' }}>
			{#snippet code({ children }: Markup)}<code class="font-mono">{@render children?.()}</code>{/snippet}
		</ParaglideMessage>
	{:else if step === 'password'}
		<ParaglideMessage message={m.recover_password_intro} inputs={{ email: ticket?.email ?? '' }}>
			{#snippet address({ children }: Markup)}<span class="font-mono text-fg">
					{@render children?.()}
				</span>{/snippet}
		</ParaglideMessage>
	{:else}
		{m.app_recovery_key_intro()}
	{/if}
{/snippet}

<svelte:head><title>{m.page_title({ page: titles[step]() })}</title></svelte:head>

<div class="mx-auto grid max-w-lg">
	<div class="grid gap-6">
		<PageHeading
			step={m.recover_step({ step: stepNumbers[step], total: 3 })}
			title={titles[step]()}
			bind:heading
			children={lead}
		/>

		{#if step === 'key'}
			<Panel label={m.recover_panel_key()}>
				<form class="grid gap-4" onsubmit={checkKey} aria-busy={busy !== null} novalidate>
					<div class="grid gap-2">
						<Label for="email">{m.recover_email_label()}</Label>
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
					<div class="grid gap-2">
						<Label for="recovery-key">{m.recover_key_label()}</Label>
						<Input
							id="recovery-key"
							bind:value={recoveryKey}
							autocomplete="off"
							required
							spellcheck={false}
							autocapitalize="off"
							translate="no"
							placeholder="whsp_rec_…"
							disabled={busy !== null}
							aria-invalid={keyError !== null}
							aria-describedby={keyError !== null ? 'recovery-key-error' : undefined}
						/>
						{#if keyError !== null}
							<FieldHint id="recovery-key-error" danger class="-mt-0.5">{keyError}</FieldHint>
						{/if}
					</div>
					<FormAlert message={error} />
					<div class="flex flex-wrap items-center gap-4">
						<Button type="submit" aria-disabled={busy !== null} aria-busy={busy !== null}>
							{#if busy !== null}<LoaderCircle
									class="motion-safe:animate-spin"
									strokeWidth={1.5}
									aria-hidden="true"
								/>{:else}<KeyRound strokeWidth={1.5} aria-hidden="true" />{/if}
							{m.recover_key_submit()}
						</Button>
						<Busy message={busy} spinner={false} />
					</div>
				</form>
			</Panel>
			<p class="text-sm text-fg-muted">
				<ParaglideMessage message={m.recover_remembered} inputs={{}}>
					{#snippet link({ children }: Markup)}<a class="link-quiet" href={resolve(`/app/sign-in${back.carry}`)}>
							{@render children?.()}
						</a>{/snippet}
				</ParaglideMessage>
			</p>
		{:else if step === 'password'}
			<Panel label={m.recover_panel_password()}>
				<form class="grid gap-4" onsubmit={setPassword} aria-busy={busy !== null} novalidate>
					<input
						type="email"
						class="sr-only"
						tabindex="-1"
						aria-hidden="true"
						autocomplete="username"
						value={ticket?.email}
						readonly
					/>
					<PasswordInput
						id="new-password"
						label={m.recover_password_label()}
						bind:value={password}
						email={ticket?.email ?? ''}
						strength
						autocomplete="new-password"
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
								/>{:else}<Lock strokeWidth={1.5} aria-hidden="true" />{/if}
							{m.recover_password_submit()}
						</Button>
						<Busy message={busy} spinner={false} />
					</div>
				</form>
			</Panel>
		{:else}
			<RecoveryKeyStep
				email={session.email ?? ''}
				recoveryKey={newRecoveryKey}
				onconfirmed={() => {
					newRecoveryKey = '';
					void goto(back.next);
				}}
			/>
		{/if}
	</div>
</div>
