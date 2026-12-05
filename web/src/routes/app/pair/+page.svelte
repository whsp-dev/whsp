<script lang="ts">
	import Check from '@lucide/svelte/icons/check';
	import TerminalSquare from '@lucide/svelte/icons/square-terminal';
	import { tick } from 'svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import Busy from '$lib/components/app/Busy.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import { Button } from '$lib/components/ui/button';
	import { ApiError, type PairingLookup } from '$lib/api/client';
	import { session } from '$lib/app/instance';
	import { errorMessage, PAIRING_MISMATCH, PAIRING_TAKEN } from '$lib/app/messages';
	import {
		checkPairing,
		looksLikePairingKey,
		pairLinkOf,
		pairLinkSuffix,
		PairingKeyMismatchError
	} from '$lib/app/pairing';

	// `whsp login` prints /app/pair?code=XXXX-XXXX#pub=<cliPub>. This page checks the key in the fragment against the server's copy
	// of the pairing, shows what is asking, and on approval seals the account's session and vault key to that key (docs/PROTOCOL.md
	// §5). Signed out or locked, it goes through sign-in, which brings the visitor back here with the code and the fragment.
	type View =
		| { kind: 'incomplete' }
		| { kind: 'checking' }
		| { kind: 'ready'; lookup: PairingLookup }
		| { kind: 'approved'; lookup: PairingLookup }
		| { kind: 'mismatch' }
		| { kind: 'taken' }
		| { kind: 'gone'; message: string }
		| { kind: 'failed'; message: string };

	const link = pairLinkOf(page.url) ?? { code: null, cliPublicKey: null };
	const code = link.code;
	const cliPublicKey = link.cliPublicKey;
	const complete = code !== null && cliPublicKey !== null && looksLikePairingKey(cliPublicKey);

	let view = $state<View>(complete ? { kind: 'checking' } : { kind: 'incomplete' });
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);
	let heading = $state<HTMLHeadingElement | null>(null);
	let started = false;

	const titles: Record<View['kind'], string> = {
		incomplete: 'This link is incomplete',
		checking: 'Approve a sign-in',
		ready: 'Approve a sign-in',
		approved: 'Sign-in approved',
		mismatch: 'Don’t approve this sign-in',
		taken: 'Already approved',
		gone: 'This code has expired',
		failed: 'Approve a sign-in'
	};

	$effect(() => {
		if (!complete) return;
		if (session.status !== 'unlocked') {
			if (view.kind === 'approved') return;
			void goto(resolve(`/app/sign-in${pairLinkSuffix(link, 'pair')}`), { replaceState: true });
		} else if (!started) {
			started = true;
			void check();
		}
	});

	async function show(next: View) {
		view = next;
		await tick();
		heading?.focus();
	}

	/** Where a refusal leaves the page: a dead end with its own wording, or the same view with the message under the button. */
	function settle(caught: unknown): View | null {
		if (caught instanceof PairingKeyMismatchError) return { kind: 'mismatch' };
		if (caught instanceof ApiError) {
			if (caught.code === 'not_found') return { kind: 'gone', message: errorMessage(caught, 'pair') };
			if (caught.code === 'pairing_taken' || caught.code === 'pairing_not_minted') return { kind: 'taken' };
		}
		return null;
	}

	async function check() {
		if (code === null || cliPublicKey === null) return;
		view = { kind: 'checking' };
		try {
			const lookup = await session.lookupPairing(code);
			const outcome = checkPairing(lookup, cliPublicKey);
			view = outcome === 'ready' ? { kind: 'ready', lookup } : { kind: outcome };
		} catch (caught) {
			view = settle(caught) ?? { kind: 'failed', message: errorMessage(caught, 'pair') };
		}
	}

	async function approve() {
		if (view.kind !== 'ready' || code === null || cliPublicKey === null) return;
		const lookup = view.lookup;
		error = null;
		busy = 'Sealing your session to the terminal’s key…';
		try {
			await session.approvePairing(code, cliPublicKey);
			await show({ kind: 'approved', lookup });
		} catch (caught) {
			const next = settle(caught);
			if (next === null) error = errorMessage(caught, 'pair');
			else await show(next);
		} finally {
			busy = null;
		}
	}
</script>

<svelte:head><title>Approve sign-in · whsp</title></svelte:head>

<div class="mx-auto grid max-w-lg">
	<div class="grid gap-6">
		<PageHeading title={titles[view.kind]} bind:heading>
			{#if view.kind === 'ready' || view.kind === 'checking' || view.kind === 'failed'}
				A terminal ran <span class="font-mono text-fg">whsp login</span> and asks to use your account. Approve it only if
				it shows the same code.
			{/if}
		</PageHeading>

		{#if view.kind === 'incomplete'}
			<p class="font-sans text-sm leading-relaxed text-fg-muted">
				Open the whole link <span class="font-mono text-fg">whsp login</span> printed, including the part after
				<span class="font-mono text-fg">#pub=</span>: it carries the terminal’s key, which never reaches the server and
				lets this page check it. If the terminal has stopped waiting, run
				<span class="font-mono text-fg">whsp login</span> again.
			</p>
		{:else if view.kind === 'checking'}
			<Busy message="Checking the code with the server…" />
		{:else if view.kind === 'failed'}
			<FormAlert message={view.message} />
			<div><Button variant="outline" onclick={check}>Try again</Button></div>
		{:else if view.kind === 'ready'}
			<Panel label="whsp login" meta="p-256 · sealed here">
				<div class="grid gap-5">
					<dl class="grid gap-4 text-sm sm:grid-cols-[auto_minmax(0,1fr)] sm:gap-x-6 sm:gap-y-3">
						<dt class="text-xs tracking-widest text-fg-muted uppercase sm:self-center">Code</dt>
						<dd class="text-2xl tracking-[0.2em] text-phosphor" data-testid="pair-code">
							{view.lookup.user_code}
						</dd>
						<dt class="text-xs tracking-widest text-fg-muted uppercase sm:self-center">Device</dt>
						<dd class="flex min-w-0 items-center gap-2">
							<TerminalSquare class="size-4 shrink-0 text-fg-muted" strokeWidth={1.5} aria-hidden="true" />
							<span class="truncate" data-testid="pair-device">{view.lookup.device_name}</span>
						</dd>
						<dt class="text-xs tracking-widest text-fg-muted uppercase sm:self-center">Account</dt>
						<dd class="truncate">{session.email}</dd>
					</dl>
					<p class="font-sans text-sm leading-relaxed text-fg-muted">
						The terminal gets a session of its own and the key to your vault, with every topic in it. They are sealed to
						its key on this device, so the server passes on only ciphertext.
					</p>
					<FormAlert message={error} />
					<div class="flex flex-wrap items-center gap-3">
						<Button onclick={approve} disabled={busy !== null}>
							<Check strokeWidth={1.5} aria-hidden="true" />
							Approve sign-in
						</Button>
						<Button variant="outline" href={resolve('/app')}>Don’t approve</Button>
						<Busy message={busy} />
					</div>
				</div>
			</Panel>
			<p class="font-sans text-xs text-fg-muted">
				Not you, or a code you don’t recognise? Leave it: the code stops working in 10 minutes.
			</p>
		{:else if view.kind === 'approved'}
			<p class="font-sans text-sm leading-relaxed text-fg-muted" role="status">
				<span class="font-mono text-fg">{view.lookup.device_name}</span> is signed in as
				<span class="font-mono text-fg">{session.email}</span>. The terminal picks up its sealed session within a few
				seconds; you can close this tab.
			</p>
		{:else if view.kind === 'mismatch'}
			<FormAlert message={PAIRING_MISMATCH} />
		{:else if view.kind === 'taken'}
			<p class="font-sans text-sm leading-relaxed text-fg-muted">{PAIRING_TAKEN}</p>
		{:else}
			<p class="font-sans text-sm leading-relaxed text-fg-muted">{view.message}</p>
		{/if}

		{#if view.kind !== 'ready' && view.kind !== 'checking'}
			<p class="text-sm text-fg-muted">
				<a class="link-quiet" href={resolve('/app')}>Back to your topics</a>
			</p>
		{/if}
	</div>
</div>
