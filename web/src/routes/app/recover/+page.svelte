<script lang="ts">
	import { tick } from 'svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import Busy from '$lib/components/app/Busy.svelte';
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
	import { pairingReturn } from '$lib/app/pairingReturn';
	import { PASSWORD_MIN } from '$lib/app/password';
	import { graphemes } from '$lib/app/text';
	import type { RecoveryTicket } from '$lib/app/session.svelte';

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
	let heading = $state<HTMLHeadingElement | null>(null);
	// A `whsp login` waiting for approval, which finishing here leads back to.
	const back = pairingReturn(page.url);

	const titles: Record<Step, string> = {
		key: 'Recover your account',
		password: 'Choose a new password',
		saved: 'Save your new recovery key'
	};

	async function go(next: Step) {
		step = next;
		await tick();
		heading?.focus();
	}

	async function checkKey(event: SubmitEvent) {
		event.preventDefault();
		error = null;
		busy = 'Checking the recovery key…';
		try {
			ticket = await session.startRecovery(email, recoveryKey);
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
		error = null;
		if (ticket === null) return;
		if (graphemes(password).length < PASSWORD_MIN) {
			error = `Use at least ${PASSWORD_MIN} characters for your password.`;
			return;
		}
		busy = 'Wrapping your vault under the new password…';
		try {
			newRecoveryKey = await session.finishRecovery(ticket, password);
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

<svelte:head><title>{titles[step]} · whsp</title></svelte:head>

<div class="mx-auto grid max-w-lg">
	<div class="grid gap-6">
		<PageHeading
			step={`Step ${step === 'key' ? 1 : step === 'password' ? 2 : 3} of 3`}
			title={titles[step]}
			bind:heading
		/>

		{#if step === 'key'}
			<p class="max-w-prose font-sans text-sm text-fg-muted">
				Your recovery key (<code class="font-mono">whsp_rec_…</code>) came with your account. It opens your vault here,
				in the browser; the server only checks that it’s yours.
			</p>
			<Panel label="recovery key">
				<form class="grid gap-4" onsubmit={checkKey} aria-busy={busy !== null}>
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
					<div class="grid gap-2">
						<Label for="recovery-key">Recovery key</Label>
						<Input
							id="recovery-key"
							bind:value={recoveryKey}
							autocomplete="off"
							required
							spellcheck={false}
							autocapitalize="off"
							placeholder="whsp_rec_…"
							disabled={busy !== null}
						/>
					</div>
					<FormAlert message={error} />
					<div class="flex flex-wrap items-center gap-4">
						<Button type="submit" disabled={busy !== null}>Check recovery key</Button>
						<Busy message={busy} />
					</div>
				</form>
			</Panel>
			<p class="text-sm text-fg-muted">
				Remembered it? <a class="link-quiet" href={resolve(`/app/sign-in${back.carry}`)}> Sign in </a>
			</p>
		{:else if step === 'password'}
			<p class="max-w-prose font-sans text-sm text-fg-muted">
				The key opened the vault of <span class="font-mono text-fg">{ticket?.email}</span>. A new password also replaces
				your recovery key and signs out your other devices, the CLI included.
			</p>
			<Panel label="new password">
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
						label="New password"
						bind:value={password}
						email={ticket?.email ?? ''}
						strength
						autocomplete="new-password"
						disabled={busy !== null}
					/>
					<FormAlert message={error} />
					<div class="flex flex-wrap items-center gap-4">
						<Button type="submit" disabled={busy !== null}>Set new password</Button>
						<Busy message={busy} />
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
