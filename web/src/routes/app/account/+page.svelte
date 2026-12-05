<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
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
	import { m } from '$lib/paraglide/messages';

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
		busy = m.account_busy();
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

		<Panel label={m.account_delete_panel()} meta={m.account_delete_panel_meta()} active={false}>
			<form class="grid gap-4" onsubmit={remove} aria-busy={busy !== null}>
				<h2 class="text-sm font-semibold">{m.account_delete_heading()}</h2>
				<p class="font-sans text-sm leading-relaxed text-fg-muted">
					{m.account_delete_explainer()}
				</p>
				<p class="font-sans text-sm leading-relaxed text-fg-muted">
					<ParaglideMessage message={m.account_delete_backups} inputs={{ host: 'whsp.dev' }}>
						{#snippet link({ children }: Markup)}<a class="link-quiet" href={resolve('/delete-account')}>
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
