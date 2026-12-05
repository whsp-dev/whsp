<script lang="ts">
	import Eye from '@lucide/svelte/icons/eye';
	import EyeOff from '@lucide/svelte/icons/eye-off';
	import Pencil from '@lucide/svelte/icons/pencil';
	import Trash from '@lucide/svelte/icons/trash-2';
	import { tick } from 'svelte';
	import * as AlertDialog from '$lib/components/ui/alert-dialog';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { errorMessage } from '$lib/app/messages';
	import type { Session } from '$lib/app/session.svelte';
	import type { VaultTopic } from '$lib/crypto';
	import CopyButton from './CopyButton.svelte';
	import FormAlert from './FormAlert.svelte';

	// One topic: what a publisher needs (the topic id, the publish key and a `whsp pub` line), the secret key behind a reveal, and
	// rename and delete.
	let { topic, session, ondeleted }: { topic: VaultTopic; session: Session; ondeleted: () => void } = $props();

	let renaming = $state(false);
	let newName = $state('');
	let revealed = $state(false);
	let confirming = $state(false);
	let busy = $state(false);
	let error = $state<string | null>(null);
	let renameButton = $state<HTMLButtonElement | null>(null);
	let renameInput = $state<HTMLInputElement | null>(null);

	const snippet = $derived(`export WHSP_PUB_KEY=${topic.public_key}\nwhsp pub "Hello from ${topic.name}"`);
	const secretId = $derived(`secret-${topic.topic_id}`);

	async function startRename() {
		newName = topic.name;
		error = null;
		renaming = true;
		await tick();
		renameInput?.select();
	}

	async function stopRename() {
		renaming = false;
		await tick();
		renameButton?.focus();
	}

	function cancelOnEscape(event: KeyboardEvent) {
		if (event.key === 'Escape') void stopRename();
	}

	async function rename(event: SubmitEvent) {
		event.preventDefault();
		busy = true;
		error = null;
		try {
			await session.renameTopic(topic.topic_id, newName);
			await stopRename();
		} catch (caught) {
			error = errorMessage(caught, 'vault');
		} finally {
			busy = false;
		}
	}

	async function remove() {
		busy = true;
		error = null;
		try {
			await session.deleteTopic(topic.topic_id);
			confirming = false;
			ondeleted();
		} catch (caught) {
			confirming = false;
			error = errorMessage(caught, 'vault');
		} finally {
			busy = false;
		}
	}
</script>

<article
	aria-labelledby={`name-${topic.topic_id}`}
	class="border border-hairline bg-surface transition-colors hover:border-t-phosphor"
	style="border-top-width: 2px"
>
	<header class="flex items-center justify-between gap-3 border-b border-dashed border-hairline px-4 py-2">
		{#if renaming}
			<form class="flex flex-1 flex-wrap items-center gap-2" onsubmit={rename}>
				<Label for={`rename-${topic.topic_id}`} class="sr-only">New name for {topic.name}</Label>
				<Input
					id={`rename-${topic.topic_id}`}
					bind:ref={renameInput}
					bind:value={newName}
					autocomplete="off"
					class="h-8 max-w-xs flex-1"
					onkeydown={cancelOnEscape}
				/>
				<Button type="submit" size="sm" disabled={busy}>Save</Button>
				<Button variant="ghost" size="sm" onclick={stopRename}>Cancel</Button>
			</form>
		{:else}
			<h2 id={`name-${topic.topic_id}`} class="truncate text-sm font-semibold">{topic.name}</h2>
			<div class="flex shrink-0 gap-1">
				<Button
					bind:ref={renameButton}
					variant="ghost"
					size="icon-sm"
					onclick={startRename}
					aria-label={`Rename ${topic.name}`}
					title="Rename"
				>
					<Pencil strokeWidth={1.5} aria-hidden="true" />
				</Button>
				<AlertDialog.Root bind:open={confirming}>
					<Button
						variant="ghost"
						size="icon-sm"
						onclick={() => (confirming = true)}
						aria-label={`Delete ${topic.name}`}
						title="Delete"
						class="hover:text-danger"
					>
						<Trash strokeWidth={1.5} aria-hidden="true" />
					</Button>
					<AlertDialog.Content>
						<AlertDialog.Title class="text-sm font-semibold">Delete “{topic.name}”?</AlertDialog.Title>
						<AlertDialog.Description class="font-sans text-sm text-fg-muted">
							Its keys leave your vault on every device. Anything still publishing with its publish key will send to a
							topic nobody can read, and its messages can’t be opened again.
						</AlertDialog.Description>
						<div class="flex justify-end gap-2">
							<AlertDialog.Cancel>
								{#snippet child({ props })}<Button variant="outline" {...props}>Keep it</Button>{/snippet}
							</AlertDialog.Cancel>
							<AlertDialog.Action onclick={remove} disabled={busy}>
								{#snippet child({ props })}<Button variant="destructive" {...props}>Delete topic</Button>{/snippet}
							</AlertDialog.Action>
						</div>
					</AlertDialog.Content>
				</AlertDialog.Root>
			</div>
		{/if}
	</header>

	<dl class="grid grid-cols-[minmax(0,1fr)] gap-4 p-4 text-xs">
		<div class="grid min-w-0 grid-cols-[minmax(0,1fr)] gap-1">
			<dt class="text-fg-muted">Topic id</dt>
			<dd class="flex min-w-0 items-center gap-2">
				<code class="break-all">{topic.topic_id}</code>
				<CopyButton value={topic.topic_id} label={`Copy topic id of ${topic.name}`} />
			</dd>
		</div>
		<div class="grid min-w-0 grid-cols-[minmax(0,1fr)] gap-1">
			<dt class="text-fg-muted">Publish key <span class="font-sans">(can send, can’t read)</span></dt>
			<dd class="flex min-w-0 items-center gap-2">
				<code class="break-all" data-testid="publish-key">{topic.public_key}</code>
				<CopyButton value={topic.public_key} label={`Copy publish key of ${topic.name}`} />
			</dd>
		</div>
		<div class="grid min-w-0 grid-cols-[minmax(0,1fr)] gap-1">
			<dt class="text-fg-muted">Send from a shell</dt>
			<dd class="flex min-w-0 items-start gap-2">
				<pre class="min-w-0 flex-1 border border-hairline bg-subtle px-3 py-2 break-all whitespace-pre-wrap"><code
						>{snippet}</code
					></pre>
				<CopyButton value={snippet} label={`Copy the whsp pub lines for ${topic.name}`} />
			</dd>
		</div>
		<div class="grid min-w-0 grid-cols-[minmax(0,1fr)] gap-1">
			<dt class="text-fg-muted">Secret key</dt>
			<dd class="grid gap-2">
				<Button
					variant="outline"
					size="sm"
					class="justify-self-start"
					onclick={() => (revealed = !revealed)}
					aria-expanded={revealed}
					aria-controls={secretId}
				>
					{#if revealed}<EyeOff strokeWidth={1.5} aria-hidden="true" />{:else}<Eye
							strokeWidth={1.5}
							aria-hidden="true"
						/>{/if}
					{revealed ? 'Hide' : 'Reveal'} secret key
				</Button>
				<div id={secretId} hidden={!revealed} class="grid gap-2">
					{#if revealed}
						<p class="font-sans text-fg-muted">
							It opens every message on this topic. Give it only to devices that should read them.
						</p>
						<div class="flex min-w-0 items-center gap-2">
							<code class="break-all text-warning" data-testid="secret-key">{topic.private_key}</code>
							<CopyButton value={topic.private_key} label={`Copy secret key of ${topic.name}`} />
						</div>
					{/if}
				</div>
			</dd>
		</div>
	</dl>
	{#if error !== null}
		<div class="px-4 pb-4"><FormAlert message={error} /></div>
	{/if}
</article>
