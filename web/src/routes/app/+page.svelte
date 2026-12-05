<script lang="ts">
	import Plus from '@lucide/svelte/icons/plus';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import Busy from '$lib/components/app/Busy.svelte';
	import FormAlert from '$lib/components/app/FormAlert.svelte';
	import TopicCard from '$lib/components/app/TopicCard.svelte';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { session } from '$lib/app/instance';
	import { errorMessage } from '$lib/app/messages';

	// The topics in the decrypted vault. Adding one makes its keys here; every change is saved encrypted, against the revision read.
	let name = $state('');
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);
	let nameInput = $state<HTMLInputElement | null>(null);
	const topics = $derived(session.vault?.topics ?? []);

	$effect(() => {
		if (session.status !== 'unlocked') void goto(resolve('/app/sign-in'), { replaceState: true });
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
	<div class="grid grid-cols-[minmax(0,1fr)] gap-8">
		<div class="grid gap-2">
			<p class="text-xs tracking-widest text-phosphor uppercase">
				Vault · {topics.length} topic{topics.length === 1 ? '' : 's'}
			</p>
			<h1 class="text-2xl font-semibold tracking-tight">Topics</h1>
			<p class="max-w-prose font-sans text-sm text-fg-muted">
				Each topic has its own keys. Give a publish key to whatever sends alerts: it can send to that topic and nothing
				else. The secret key reads them; it stays in your vault.
			</p>
		</div>

		<form class="grid max-w-xl gap-2" onsubmit={add} aria-busy={busy !== null}>
			<Label for="new-topic">New topic</Label>
			<div class="flex gap-2">
				<Input
					id="new-topic"
					bind:ref={nameInput}
					bind:value={name}
					autocomplete="off"
					placeholder="alerts"
					required
					disabled={busy !== null}
				/>
				<Button type="submit" disabled={busy !== null}>
					<Plus strokeWidth={1.5} aria-hidden="true" />
					Add topic
				</Button>
			</div>
			<FormAlert message={error} />
			<Busy message={busy} />
		</form>

		{#if topics.length === 0}
			<p class="border border-dashed border-hairline px-4 py-6 font-sans text-sm text-fg-muted">
				No topics yet. Add one to get a publish key for your scripts, servers and CI.
			</p>
		{:else}
			<ul class="grid grid-cols-[minmax(0,1fr)] gap-4" aria-label="Your topics">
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
