<script lang="ts">
	import Info from '@lucide/svelte/icons/info';
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import Lock from '@lucide/svelte/icons/lock';
	import LockKeyhole from '@lucide/svelte/icons/lock-keyhole';
	import Plus from '@lucide/svelte/icons/plus';
	import Webhook from '@lucide/svelte/icons/webhook';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import type { Markup } from '$lib/i18n';
	import { goto } from '$app/navigation';
	import { page } from '$app/state';
	import Busy from '$lib/components/app/Busy.svelte';
	import ChoiceCards from '$lib/components/app/ChoiceCards.svelte';
	import Cursor from '$lib/components/app/Cursor.svelte';
	import FieldHint from '$lib/components/app/FieldHint.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import Notice from '$lib/components/app/Notice.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import TopicCard from '$lib/components/app/TopicCard.svelte';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { limits, session } from '$lib/app/instance';
	import { atLeast } from '$lib/app/busy';
	import { m } from '$lib/paraglide/messages';
	import { errorMessage, isAboutTopicName, newerVault } from '$lib/app/messages';
	import { signInHref } from '$lib/app/returnTo';
	import type { TopicKind } from '$lib/crypto';

	// The topics in the decrypted vault. Adding one makes its keys here; every change is saved encrypted, against the revision read.
	let name = $state('');
	/** How the new topic receives messages: sealed when the form opens, and the only way where the server takes no webhooks. */
	let kind = $state<TopicKind>('sealed');
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);
	let nameError = $state<string | null>(null);
	let nameInput = $state<HTMLInputElement | null>(null);
	const topics = $derived(session.vault?.topics ?? []);

	$effect(() => {
		if (session.status !== 'unlocked') void goto(signInHref(page.url), { replaceState: true });
	});

	// Each load of the topics sends the server any webhook URL it hasn't taken yet: a new one whose call failed, say.
	$effect(() => {
		if (session.status === 'unlocked') void session.checkWebhookTokens();
	});

	// Arriving from a link to the form (the inbox's "Add a topic"): the cursor goes straight to the name.
	$effect(() => {
		if (page.url.hash === '#new-topic') nameInput?.focus();
	});

	async function add(event: SubmitEvent) {
		event.preventDefault();
		error = null;
		nameError = null;
		busy = m.topics_adding();
		try {
			await atLeast(session.addTopic(name, limits.webhooks ? kind : 'sealed'));
			name = '';
			kind = 'sealed';
		} catch (caught) {
			if (isAboutTopicName(caught)) nameError = errorMessage(caught, 'vault');
			else error = errorMessage(caught, 'vault');
		} finally {
			busy = null;
		}
	}
</script>

<svelte:head><title>{m.page_title({ page: m.topics_title() })}</title></svelte:head>

{#if session.status === 'unlocked'}
	<div class="grid grid-cols-[minmax(0,1fr)] gap-10">
		<div class="flex flex-wrap items-end justify-between gap-6">
			<PageHeading title={m.topics_title()}>
				{m.topics_intro()}
			</PageHeading>
			<!-- One quiet line, as the inbox shows its connection: what the vault holds and whether it can change. -->
			<p
				class="flex items-center gap-2 border border-hairline bg-surface px-3 py-1.5 text-xs text-fg-muted"
				data-testid="vault-status"
			>
				<LockKeyhole
					class="size-3.5 shrink-0 {session.editable ? 'text-phosphor' : 'text-warning'}"
					strokeWidth={1.5}
					aria-hidden="true"
				/>
				<span class="text-fg">{session.editable ? m.topics_vault_sealed() : m.topics_vault_read_only()}</span>
				<span aria-hidden="true">·</span>
				<span>{m.topics_count({ count: topics.length, max: limits.topics })}</span>
			</p>
		</div>

		{#if !session.editable}
			<Notice tone="warning" icon={Info} data-testid="newer-vault">{newerVault()}</Notice>
		{/if}

		<form class="grid gap-3 border border-hairline bg-surface p-4" onsubmit={add} aria-busy={busy !== null} novalidate>
			<Label for="new-topic">{m.topics_new_label()}</Label>
			<div class="flex flex-col gap-2 sm:flex-row">
				<div class="flex min-w-0 flex-1">
					<span
						class="hidden shrink-0 items-center border border-r-0 border-hairline-strong bg-elevated px-3 text-xs text-fg-muted sm:flex"
						aria-hidden="true"
						translate="no"
					>
						<span class="text-phosphor">$</span>&nbsp;whsp topics add
					</span>
					<Input
						id="new-topic"
						bind:ref={nameInput}
						bind:value={name}
						autocomplete="off"
						spellcheck={false}
						placeholder={m.topics_new_placeholder()}
						required
						disabled={busy !== null || !session.editable}
						aria-invalid={nameError !== null}
						aria-describedby={nameError !== null ? 'new-topic-error' : undefined}
					/>
				</div>
				<Button type="submit" disabled={busy !== null || !session.editable}>
					{#if busy === null}
						<Plus strokeWidth={1.5} aria-hidden="true" />
					{:else}
						<LoaderCircle class="motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />
					{/if}
					{m.topics_add()}
				</Button>
			</div>
			{#if nameError !== null}
				<FieldHint id="new-topic-error" danger class="-mt-1.5">{nameError}</FieldHint>
			{/if}
			{#if limits.webhooks}
				<!-- Two equal ways in, fixed for the topic's life (design/webhooks.md); a server without webhooks offers only one. -->
				{#snippet sealedNote()}
					<ParaglideMessage message={m.topics_kind_sealed_note} inputs={{ command: 'whsp pub' }}>
						{#snippet code({ children }: Markup)}<code class="font-mono" translate="no">
								{@render children?.()}
							</code>{/snippet}
					</ParaglideMessage>
				{/snippet}
				{#snippet webhookNote()}{m.topics_kind_webhook_note({ server: page.url.host })}{/snippet}
				{#snippet fixed()}{m.topics_kind_fixed()}{/snippet}
				<ChoiceCards
					legend={m.topics_kind_label()}
					name="new-topic-kind"
					bind:value={kind}
					disabled={busy !== null || !session.editable}
					options={[
						{ value: 'sealed', label: m.topics_kind_sealed(), icon: Lock, description: sealedNote },
						{ value: 'webhook', label: m.topics_kind_webhook(), icon: Webhook, description: webhookNote }
					]}
					hint={fixed}
					class="mt-1"
				/>
			{/if}
			<FormAlert message={error} />
			<!-- Out of the layout, so an idle form has no gap where the status would be. -->
			<p role="status" class="sr-only">{busy ?? ''}</p>
		</form>

		{#if topics.length === 0}
			<div
				class="grid gap-4 border border-dashed border-hairline-strong p-6 sm:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]"
			>
				<div class="grid content-center gap-2">
					<p class="text-sm font-semibold">{m.topics_empty_title()}</p>
					<p class="font-sans text-sm text-fg-muted">
						{m.topics_empty_body()}
					</p>
				</div>
				<pre
					class="self-center border border-hairline bg-canvas px-4 py-3 text-xs leading-relaxed whitespace-pre-wrap text-fg-muted"
					aria-hidden="true"><span class="text-phosphor">$</span> whsp pub "backup finished"
<span class="text-phosphor">✓</span> sealed here · the server relays ciphertext
<span class="text-phosphor">$</span> <Cursor /></pre>
			</div>
		{:else}
			<ul class="grid grid-cols-[minmax(0,1fr)] gap-5" aria-label={m.topics_list_label()}>
				{#each topics as topic (topic.topic_id)}
					<li>
						<TopicCard {topic} {session} maxTtlSeconds={limits.maxTtlSeconds} ondeleted={() => nameInput?.focus()} />
					</li>
				{/each}
			</ul>
		{/if}
	</div>
{:else}
	<h1 class="sr-only">{m.topics_title()}</h1>
	<Busy message={m.topics_opening_signin()} />
{/if}
