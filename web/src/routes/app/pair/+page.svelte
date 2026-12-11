<script lang="ts">
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import Check from '@lucide/svelte/icons/check';
	import TerminalSquare from '@lucide/svelte/icons/square-terminal';
	import { tick } from 'svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import Busy from '$lib/components/app/Busy.svelte';
	import FieldHint from '$lib/components/app/FieldHint.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import { Button } from '$lib/components/ui/button';
	import { ApiError, type PairingLookup } from '$lib/api/client';
	import { session } from '$lib/app/instance';
	import { errorMessage, pairingMismatch, pairingTaken } from '$lib/app/messages';
	import {
		checkPairing,
		looksLikePairingKey,
		pairLinkOf,
		pairLinkSuffix,
		PairingKeyMismatchError,
		UNNAMED_CLI
	} from '$lib/app/pairing';
	import { atLeast, MIN_BUSY_MS } from '$lib/app/busy';
	import { m } from '$lib/paraglide/messages';

	/** The command that printed the link, as the page names it. */
	const LOGIN = 'whsp login';

	// `whsp login` prints /app/pair?code=XXXX-XXXX#pub=<cliPub>&name=<name>. This page checks the key in the fragment against the
	// server's copy of the pairing, shows what is asking (its name only ever from the fragment), and on approval seals the account's
	// session and vault key to that key (docs/PROTOCOL.md §5). Signed out or locked, it goes through sign-in, which brings the visitor
	// back here with the code and the fragment.
	type View =
		| { kind: 'incomplete' }
		| { kind: 'checking' }
		| { kind: 'ready'; lookup: PairingLookup }
		| { kind: 'approved'; lookup: PairingLookup }
		| { kind: 'mismatch' }
		| { kind: 'taken' }
		| { kind: 'gone'; message: string }
		| { kind: 'failed'; message: string };

	const link = pairLinkOf(page.url) ?? { code: null, cliPublicKey: null, deviceName: null };
	const code = link.code;
	const cliPublicKey = link.cliPublicKey;
	const deviceName = link.deviceName ?? UNNAMED_CLI;
	const complete = code !== null && cliPublicKey !== null && looksLikePairingKey(cliPublicKey);

	let view = $state<View>(complete ? { kind: 'checking' } : { kind: 'incomplete' });
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);
	let heading = $state<HTMLHeadingElement | null>(null);
	let started = false;

	const titles: Record<View['kind'], () => string> = {
		incomplete: m.pair_heading_incomplete,
		checking: m.pair_heading_approve,
		ready: m.pair_heading_approve,
		approved: m.pair_heading_approved,
		mismatch: m.pair_heading_mismatch,
		taken: m.pair_heading_taken,
		gone: m.pair_heading_gone,
		failed: m.pair_heading_approve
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

	// Checking as the page opens has no minimum (it's not a press); Try again holds it like any other press.
	async function check(minMs = 0) {
		if (code === null || cliPublicKey === null) return;
		view = { kind: 'checking' };
		try {
			const lookup = await atLeast(session.lookupPairing(code), minMs);
			const outcome = checkPairing(lookup, cliPublicKey);
			view = outcome === 'ready' ? { kind: 'ready', lookup } : { kind: outcome };
		} catch (caught) {
			view = settle(caught) ?? { kind: 'failed', message: errorMessage(caught, 'pair') };
		}
	}

	async function approve() {
		// Busy, the button keeps its focus (aria-disabled) but a second press does nothing.
		if (busy !== null) return;
		if (view.kind !== 'ready' || code === null || cliPublicKey === null) return;
		const lookup = view.lookup;
		error = null;
		busy = m.pair_busy();
		try {
			await atLeast(session.approvePairing(code, cliPublicKey));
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

<svelte:head><title>{m.page_title({ page: m.pair_title() })}</title></svelte:head>

<div class="mx-auto grid max-w-lg">
	<div class="grid gap-6">
		<PageHeading title={titles[view.kind]()} bind:heading>
			{#if view.kind === 'ready' || view.kind === 'checking' || view.kind === 'failed'}
				<ParaglideMessage message={m.pair_intro} inputs={{ command: LOGIN }}>
					{#snippet term({ children }: Markup)}<span class="font-mono text-fg">{@render children?.()}</span>{/snippet}
				</ParaglideMessage>
			{/if}
		</PageHeading>

		{#if view.kind === 'incomplete'}
			<p class="font-sans text-sm leading-relaxed text-fg-muted">
				<ParaglideMessage message={m.pair_incomplete} inputs={{ command: LOGIN, fragment: '#pub=' }}>
					{#snippet term({ children }: Markup)}<span class="font-mono text-fg">{@render children?.()}</span>{/snippet}
				</ParaglideMessage>
			</p>
		{:else if view.kind === 'checking'}
			<Busy message={m.pair_checking()} />
		{:else if view.kind === 'failed'}
			<FormAlert message={view.message} />
			<div><Button variant="outline" onclick={() => check(MIN_BUSY_MS)}>{m.pair_retry()}</Button></div>
		{:else if view.kind === 'ready'}
			<Panel label={LOGIN} meta={m.pair_panel_meta({ curve: 'p-256' })}>
				<div class="grid gap-5">
					<dl class="grid gap-4 text-sm sm:grid-cols-[auto_minmax(0,1fr)] sm:gap-x-6 sm:gap-y-3">
						<dt class="text-xs tracking-widest text-fg-muted uppercase sm:self-center">{m.pair_code_label()}</dt>
						<dd class="text-2xl tracking-[0.2em] text-phosphor" data-testid="pair-code">
							{view.lookup.user_code}
						</dd>
						<dt class="text-xs tracking-widest text-fg-muted uppercase sm:self-center">{m.pair_device_label()}</dt>
						<dd class="flex min-w-0 items-center gap-2">
							<TerminalSquare class="size-4 shrink-0 text-fg-muted" strokeWidth={1.5} aria-hidden="true" />
							<span class="truncate" data-testid="pair-device">{deviceName}</span>
						</dd>
						<dt class="text-xs tracking-widest text-fg-muted uppercase sm:self-center">{m.pair_account_label()}</dt>
						<dd class="truncate">{session.email}</dd>
					</dl>
					<FieldHint>{m.pair_explainer()}</FieldHint>
					<FormAlert message={error} />
					<div class="flex flex-wrap items-center gap-3">
						<Button onclick={approve} aria-disabled={busy !== null} aria-busy={busy !== null}>
							{#if busy !== null}<LoaderCircle
									class="motion-safe:animate-spin"
									strokeWidth={1.5}
									aria-hidden="true"
								/>{:else}<Check strokeWidth={1.5} aria-hidden="true" />{/if}
							{m.pair_approve()}
						</Button>
						<Button variant="outline" href={resolve('/app')}>{m.pair_decline()}</Button>
						<Busy message={busy} spinner={false} />
					</div>
				</div>
			</Panel>
			<p class="font-sans text-xs text-fg-muted">
				{m.pair_not_you()}
			</p>
		{:else if view.kind === 'approved'}
			<p class="font-sans text-sm leading-relaxed text-fg-muted" role="status">
				<ParaglideMessage message={m.pair_approved} inputs={{ device: deviceName, email: session.email ?? '' }}>
					{#snippet value({ children }: Markup)}<span class="font-mono text-fg">{@render children?.()}</span>{/snippet}
				</ParaglideMessage>
			</p>
		{:else if view.kind === 'mismatch'}
			<FormAlert message={pairingMismatch()} />
		{:else if view.kind === 'taken'}
			<p class="font-sans text-sm leading-relaxed text-fg-muted">{pairingTaken()}</p>
		{:else}
			<p class="font-sans text-sm leading-relaxed text-fg-muted">{view.message}</p>
		{/if}

		{#if view.kind !== 'ready' && view.kind !== 'checking'}
			<p class="text-sm text-fg-muted">
				<a class="link-quiet" href={resolve('/app')}>{m.pair_back()}</a>
			</p>
		{/if}
	</div>
</div>
