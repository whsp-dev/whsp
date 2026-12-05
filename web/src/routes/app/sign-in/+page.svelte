<script lang="ts">
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import Busy from '$lib/components/app/Busy.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import PasswordInput from '$lib/components/app/PasswordInput.svelte';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { session } from '$lib/app/instance';
	import { errorMessage } from '$lib/app/messages';

	// Sign in, or, with the email remembered from an earlier load, unlock: the keys never outlive the tab, so a reload asks for the
	// password again.
	const locked = $derived(session.status === 'locked' && session.email !== null);
	let email = $state('');
	let password = $state('');
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);

	$effect(() => {
		if (session.status === 'unlocked') void goto(resolve('/app'), { replaceState: true });
	});

	async function submit(event: SubmitEvent) {
		event.preventDefault();
		error = null;
		busy = 'Deriving your keys on this device…';
		try {
			await session.signIn(locked ? (session.email ?? '') : email, password);
		} catch (caught) {
			error = errorMessage(caught, 'sign-in');
			password = '';
		} finally {
			busy = null;
		}
	}
</script>

<svelte:head><title>{locked ? 'Unlock' : 'Sign in'} · whsp</title></svelte:head>

<div class="mx-auto grid max-w-lg">
	<div class="grid gap-6">
		<PageHeading title={locked ? 'Unlock your vault' : 'Sign in'}>
			{#if locked}
				Signed in as <span class="font-mono text-fg" data-testid="locked-email">{session.email}</span>. Your keys stay
				only in this tab’s memory, so after a reload the password opens the vault again.
			{:else}
				Your password turns into keys on this device. The server checks one of them and never sees the password.
			{/if}
		</PageHeading>

		{#if session.expired}
			<FormAlert message="Your session ended on the server (a password reset, perhaps). Sign in again." />
		{/if}

		<Panel label={locked ? 'unlock' : 'sign in'} meta="pbkdf2 · 600k">
			<form class="grid gap-4" onsubmit={submit} aria-busy={busy !== null}>
				{#if !locked}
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
				{/if}
				<PasswordInput id="password" label="Password" bind:value={password} disabled={busy !== null} />
				<FormAlert message={error} />
				<div class="flex flex-wrap items-center gap-4">
					<Button type="submit" disabled={busy !== null}>{locked ? 'Unlock' : 'Sign in'}</Button>
					<Busy message={busy} />
				</div>
			</form>
		</Panel>

		<nav aria-label="Other ways in" class="flex flex-wrap justify-between gap-x-6 gap-y-2 text-sm text-fg-muted">
			{#if locked}
				<p>
					Not you? <button type="button" class="link-quiet" onclick={() => session.forgetEmail()}>
						Switch account
					</button>
				</p>
			{:else}
				<p>No account? <a class="link-quiet" href={resolve('/app/sign-up')}>Create one</a></p>
			{/if}
			<a class="link-quiet" href={resolve('/app/recover')}>Forgot password?</a>
		</nav>
	</div>
</div>
