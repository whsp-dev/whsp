<script lang="ts">
	import Trash from '@lucide/svelte/icons/trash-2';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import Busy from '$lib/components/app/Busy.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import PasswordInput from '$lib/components/app/PasswordInput.svelte';
	import { Button } from '$lib/components/ui/button';
	import { session } from '$lib/app/instance';
	import { errorMessage } from '$lib/app/messages';

	// The signed-in account, and deleting it: the password again (its key proves it to the server, which never sees it), then
	// everything the server holds for the account goes and every device is signed out. What stays, and for how long, is on the
	// site's /delete-account page, which the store listings link.
	let password = $state('');
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);

	$effect(() => {
		if (session.status !== 'unlocked') void goto(resolve('/app/sign-in'), { replaceState: true });
	});

	async function remove(event: SubmitEvent) {
		event.preventDefault();
		error = null;
		busy = 'Checking your password and deleting your account…';
		try {
			await session.deleteAccount(password);
		} catch (caught) {
			error = errorMessage(caught, 'delete-account');
			password = '';
		} finally {
			busy = null;
		}
	}
</script>

<svelte:head><title>Account · whsp</title></svelte:head>

{#if session.status === 'unlocked'}
	<div class="mx-auto grid max-w-lg gap-6">
		<PageHeading title="Account">
			Signed in as <span class="font-mono text-fg" data-testid="account-page-email">{session.email}</span>.
		</PageHeading>

		<Panel label="delete account" meta="can’t be undone" active={false}>
			<form class="grid gap-4" onsubmit={remove} aria-busy={busy !== null}>
				<h2 class="text-sm font-semibold">Delete your account</h2>
				<p class="font-sans text-sm leading-relaxed text-fg-muted">
					This deletes your account from this server at once: its email address, your vault with every topic and its
					keys, every message stored for you, and every session, so each browser, CLI and phone signed in to it is
					signed out. Nobody can bring it back.
				</p>
				<p class="font-sans text-sm leading-relaxed text-fg-muted">
					On whsp.dev, encrypted backups can hold it for up to about 12 months, until they’re pruned. <a
						class="link-quiet"
						href={resolve('/delete-account')}
					>
						What’s deleted and what’s kept
					</a>.
				</p>
				<PasswordInput id="delete-password" label="Your password" bind:value={password} disabled={busy !== null} />
				<FormAlert message={error} />
				<div class="flex flex-wrap items-center gap-4">
					<Button type="submit" variant="destructive" disabled={busy !== null}>
						<Trash strokeWidth={1.5} aria-hidden="true" />
						Delete account
					</Button>
					<Busy message={busy} />
				</div>
			</form>
		</Panel>
	</div>
{:else}
	<h1 class="sr-only">Account</h1>
	<Busy message="Opening sign-in…" />
{/if}
