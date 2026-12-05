<script lang="ts">
	import Info from '@lucide/svelte/icons/info';
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import LockKeyhole from '@lucide/svelte/icons/lock-keyhole';
	import Plus from '@lucide/svelte/icons/plus';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import Busy from '$lib/components/app/Busy.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import PageHeading from '$lib/components/app/PageHeading.svelte';
	import TopicCard from '$lib/components/app/TopicCard.svelte';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { session } from '$lib/app/instance';
	import { WhspProtocol } from '$lib/crypto';
	import { errorMessage, NEWER_VAULT } from '$lib/app/messages';

	// The topics in the decrypted vault. Adding one makes its keys here; every change is saved encrypted, against the revision read.
	let name = $state('');
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);
	let nameInput = $state<HTMLInputElement | null>(null);
	const topics = $derived(session.vault?.topics ?? []);

	$effect(() => {
		if (session.status !== 'unlocked') void goto(resolve('/app/sign-in'), { replaceState: true });
	});

	// Arriving from a link to the form (the inbox's "Add a topic"): the cursor goes straight to the name.
	$effect(() => {
		if (page.url.hash === '#new-topic') nameInput?.focus();
	});

	async function add(event: SubmitEvent) {
		event.preventDefault();
		error = null;
		busy = 'Making the topic’s keys and saving your vault…';
		try {
			await session.addTopic(name);
			name = '';
		} catch (caught) {
			error = errorMessage(caught, 'vault');
		} finally {
			busy = null;
		}
	}
</script>

<svelte:head><title>Topics · whsp</title></svelte:head>

{#if session.status === 'unlocked'}
	<div class="grid grid-cols-[minmax(0,1fr)] gap-10">
		<div class="flex flex-wrap items-end justify-between gap-6">
			<PageHeading title="Topics">
				Each topic has its own keys. Give a publish key to whatever sends alerts: it can send to that topic and nothing
				else. The secret key reads them, and stays in your vault.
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
				<span class="text-fg">{session.editable ? 'Vault sealed' : 'Read only'}</span>
				<span aria-hidden="true">·</span>
				<span>{topics.length} of {WhspProtocol.MAX_TOPICS_PER_ACCOUNT} topics</span>
			</p>
		</div>

		{#if !session.editable}
			<p
				class="flex items-start gap-2 border border-warning/60 bg-warning/10 px-3 py-2 font-sans text-sm text-fg"
				data-testid="newer-vault"
			>
				<Info class="mt-0.5 size-4 shrink-0 text-warning" strokeWidth={1.5} aria-hidden="true" />
				<span>{NEWER_VAULT}</span>
			</p>
		{/if}

		<form class="grid gap-3 border border-hairline bg-surface p-4" onsubmit={add} aria-busy={busy !== null}>
			<Label for="new-topic">New topic</Label>
			<div class="flex flex-col gap-2 sm:flex-row">
				<div class="flex min-w-0 flex-1">
					<span
						class="hidden shrink-0 items-center border border-r-0 border-hairline-strong bg-elevated px-3 text-xs text-fg-muted sm:flex"
						aria-hidden="true"
					>
						<span class="text-phosphor">$</span>&nbsp;whsp topics add
					</span>
					<Input
						id="new-topic"
						bind:ref={nameInput}
						bind:value={name}
						autocomplete="off"
						spellcheck={false}
						placeholder="a name, like nas-backups"
						required
						disabled={busy !== null || !session.editable}
					/>
				</div>
				<Button type="submit" disabled={busy !== null || !session.editable}>
					{#if busy === null}
						<Plus strokeWidth={1.5} aria-hidden="true" />
					{:else}
						<LoaderCircle class="motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />
					{/if}
					Add topic
				</Button>
			</div>
			<FormAlert message={error} />
			<!-- Out of the layout, so an idle form has no gap where the status would be. -->
			<p role="status" class="sr-only">{busy ?? ''}</p>
		</form>

		{#if topics.length === 0}
			<div
				class="grid gap-4 border border-dashed border-hairline-strong p-6 sm:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]"
			>
				<div class="grid content-center gap-2">
					<p class="text-sm font-semibold">No topics yet.</p>
					<p class="font-sans text-sm text-fg-muted">
						Add one to get a publish key for your scripts, servers and CI. Then one line sends a notification, sealed
						before it leaves the machine.
					</p>
				</div>
				<pre
					class="self-center border border-hairline bg-canvas px-4 py-3 text-xs leading-relaxed whitespace-pre-wrap text-fg-muted"
					aria-hidden="true"><span class="text-phosphor">$</span> whsp pub "backup finished"
<span class="text-phosphor">✓</span> sealed here · the server relays ciphertext
<span class="text-phosphor">$</span> <span
						class="inline-block h-3 w-1.5 translate-y-0.5 bg-phosphor motion-safe:cursor-blink"></span></pre>
			</div>
		{:else}
			<ul class="grid grid-cols-[minmax(0,1fr)] gap-5" aria-label="Your topics">
				{#each topics as topic (topic.topic_id)}
					<li><TopicCard {topic} {session} ondeleted={() => nameInput?.focus()} /></li>
				{/each}
			</ul>
		{/if}
	</div>
{:else}
	<h1 class="sr-only">Topics</h1>
	<Busy message="Opening sign-in…" />
{/if}
