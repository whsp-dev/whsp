<script lang="ts">
	import Check from '@lucide/svelte/icons/check';
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import Lock from '@lucide/svelte/icons/lock';
	import LockKeyhole from '@lucide/svelte/icons/lock-keyhole';
	import Plus from '@lucide/svelte/icons/plus';
	import Webhook from '@lucide/svelte/icons/webhook';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import type { Markup } from '$lib/i18n';
	import { goto } from '$app/navigation';
	import { page } from '$app/state';
	import { tick } from 'svelte';
	import { fade } from 'svelte/transition';
	import { prefersReducedMotion } from 'svelte/motion';
	import Busy from '$lib/components/app/Busy.svelte';
	import ChoiceCards from '$lib/components/app/ChoiceCards.svelte';
	import Cursor from '$lib/components/app/Cursor.svelte';
	import FieldHint from '$lib/components/app/FieldHint.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import TopicCard from '$lib/components/app/TopicCard.svelte';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { limits, session } from '$lib/app/instance';
	import { atLeast } from '$lib/app/busy';
	import { inPlaceOf } from '$lib/app/focus';
	import { m } from '$lib/paraglide/messages';
	import { errorMessage, isAboutTopicName } from '$lib/app/messages';
	import { signInHref } from '$lib/app/returnTo';
	import type { TopicKind, VaultTopic } from '$lib/crypto';

	// The topics in the decrypted vault. Adding one makes its keys here; every change is saved encrypted, against the revision read.
	let name = $state('');
	/** How the new topic receives messages: sealed when the form opens. */
	let kind = $state<TopicKind>('sealed');
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);
	let nameError = $state<string | null>(null);
	let nameInput = $state<HTMLInputElement | null>(null);
	/** The topic just added, while Add says so (design/LANGUAGE.md, Done): its name for the status line. */
	let added = $state<string | null>(null);
	let settle: ReturnType<typeof setTimeout> | undefined;
	/** How long the button says "Added" before it's ready again, as Send says "Sent". */
	const ADDED_MS = 2000;
	const fadeIn = $derived({ duration: prefersReducedMotion.current ? 0 : 180 });
	const vaultTopics = $derived(session.vault?.topics ?? []);
	/** The topic being deleted, kept where it was until its confirm has closed: the card stays as it is until then. */
	let held = $state<{ topic: VaultTopic; index: number } | null>(null);
	const topics = $derived.by(() => {
		if (held === null || vaultTopics.some((t) => t.topic_id === held?.topic.topic_id)) return vaultTopics;
		return [...vaultTopics.slice(0, held.index), held.topic, ...vaultTopics.slice(held.index)];
	});
	let cards = $state<Record<string, HTMLElement | null | undefined>>({});
	/** The page's heading, which takes focus once the last topic is deleted. */
	let heading = $state<HTMLHeadingElement | null>(null);

	$effect(() => {
		if (session.status !== 'unlocked') void goto(signInHref(page.url), { replaceState: true });
	});

	// Each load of the topics sends the server any webhook URL it hasn't taken yet: a new one whose call failed, say.
	$effect(() => {
		if (session.status === 'unlocked') void session.checkTopics();
	});

	// Arriving from a link to the form (the inbox's "Add a topic"): the cursor goes straight to the name.
	$effect(() => {
		if (page.url.hash === '#new-topic') nameInput?.focus();
	});

	$effect(() => () => clearTimeout(settle));

	/** Deletes [topic] from the vault, its card kept meanwhile; a topic already gone counts as deleted. Throws a refusal. */
	async function deleteTopic(topic: VaultTopic) {
		held = {
			topic,
			index: Math.max(
				0,
				topics.findIndex((t) => t.topic_id === topic.topic_id)
			)
		};
		try {
			await atLeast(session.deleteTopic(topic.topic_id));
		} catch (caught) {
			held = null;
			throw caught;
		}
	}

	/** The confirm has closed: the card goes, and focus moves to the topic that took its place, else the page's heading. */
	async function deleted(topicId: string) {
		const index = topics.findIndex((t) => t.topic_id === topicId);
		held = null;
		await tick();
		const next = inPlaceOf(topics, index);
		((next === undefined ? null : cards[next.topic_id]) ?? heading)?.focus();
	}

	async function add(event: SubmitEvent) {
		event.preventDefault();
		clearTimeout(settle);
		added = null;
		error = null;
		nameError = null;
		busy = m.topics_adding();
		try {
			await atLeast(session.addTopic(name, kind));
			added = name.trim();
			settle = setTimeout(() => (added = null), ADDED_MS);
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
			<PageHeading title={m.topics_title()} bind:heading>
				{m.topics_intro()}
			</PageHeading>
			<!-- One quiet line, as the inbox shows its connection: what the vault holds. -->
			<p
				class="flex items-center gap-2 border border-hairline bg-surface px-3 py-1.5 text-xs text-fg-muted"
				data-testid="vault-status"
			>
				<LockKeyhole class="size-3.5 shrink-0 text-phosphor" strokeWidth={1.5} aria-hidden="true" />
				<span class="text-fg">{m.topics_vault_sealed()}</span>
				<span aria-hidden="true">·</span>
				<span>{m.topics_count({ count: topics.length, max: limits.topics })}</span>
			</p>
		</div>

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
						disabled={busy !== null}
						aria-invalid={nameError !== null}
						aria-describedby={nameError !== null ? 'new-topic-error' : undefined}
					/>
				</div>
				<!-- Keeps its size throughout (the idle label, hidden, holds it): what changes is its icon and word. -->
				<Button type="submit" disabled={busy !== null} data-phase={added !== null ? 'added' : 'idle'}>
					<span class="grid">
						<span class="invisible col-start-1 row-start-1 inline-flex items-center gap-2" aria-hidden="true">
							<Plus class="size-4" strokeWidth={1.5} />
							{m.topics_add()}
						</span>
						{#key added !== null}
							<span class="col-start-1 row-start-1 inline-flex items-center justify-center gap-2" in:fade={fadeIn}>
								{#if busy !== null}
									<LoaderCircle class="size-4 motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />
									{m.topics_add()}
								{:else if added !== null}
									<Check class="size-4" strokeWidth={2} aria-hidden="true" />
									{m.topics_added()}
								{:else}
									<Plus class="size-4" strokeWidth={1.5} aria-hidden="true" />
									{m.topics_add()}
								{/if}
							</span>
						{/key}
					</span>
				</Button>
			</div>
			{#if nameError !== null}
				<FieldHint id="new-topic-error" danger class="-mt-1.5">{nameError}</FieldHint>
			{/if}
			<!-- Two equal ways in, fixed for the topic's life (design/webhooks.md). -->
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
				disabled={busy !== null}
				options={[
					{ value: 'sealed', label: m.topics_kind_sealed(), icon: Lock, description: sealedNote },
					{ value: 'webhook', label: m.topics_kind_webhook(), icon: Webhook, description: webhookNote }
				]}
				hint={fixed}
				class="mt-1"
			/>
			<FormAlert message={error} />
			<!-- Out of the layout, so an idle form has no gap where the status would be. -->
			<p role="status" class="sr-only">
				{#if busy !== null}{busy}{:else if added !== null}{m.topics_status_added({ name: added })}{/if}
			</p>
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
						<TopicCard
							{topic}
							{session}
							maxTtlSeconds={limits.maxTtlSeconds}
							paused={limits.paused.includes(topic.topic_id)}
							gone={session.goneTopics.has(topic.topic_id)}
							maxTopics={limits.topics}
							sellsPro={limits.upgradeMonthlyUrl !== null}
							ondelete={() => deleteTopic(topic)}
							ondeleted={() => void deleted(topic.topic_id)}
							bind:ref={cards[topic.topic_id]}
						/>
					</li>
				{/each}
			</ul>
		{/if}
	</div>
{:else}
	<h1 class="sr-only">{m.topics_title()}</h1>
	<Busy message={m.topics_opening_signin()} />
{/if}
