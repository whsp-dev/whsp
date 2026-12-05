<script lang="ts">
	import Bell from '@lucide/svelte/icons/bell';
	import BellOff from '@lucide/svelte/icons/bell-off';
	import Eye from '@lucide/svelte/icons/eye';
	import EyeOff from '@lucide/svelte/icons/eye-off';
	import Pencil from '@lucide/svelte/icons/pencil';
	import Send from '@lucide/svelte/icons/send';
	import Terminal from '@lucide/svelte/icons/terminal';
	import Trash from '@lucide/svelte/icons/trash-2';
	import TriangleAlert from '@lucide/svelte/icons/triangle-alert';
	import { tick } from 'svelte';
	import { Tabs } from 'bits-ui';
	import * as AlertDialog from '$lib/components/ui/alert-dialog';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { errorMessage } from '$lib/app/messages';
	import type { Session } from '$lib/app/session.svelte';
	import type { VaultTopic } from '$lib/crypto';
	import CopyButton from './CopyButton.svelte';
	import FormAlert from './FormAlert.svelte';
	import KeyField from './KeyField.svelte';
	import SendForm from './SendForm.svelte';

	// One topic: what a publisher needs (the topic id, the publish key, and two ways to send: the `whsp pub` lines for a script, or
	// a test from this browser), the secret key behind a reveal, and mute, rename and delete. A vault a newer whsp wrote is only read here, so those three are off for it ([Session.editable]).
	let { topic, session, ondeleted }: { topic: VaultTopic; session: Session; ondeleted: () => void } = $props();

	let renaming = $state(false);
	let newName = $state('');
	let revealed = $state(false);
	let sendWay = $state<'terminal' | 'browser'>('terminal');
	let confirming = $state(false);
	let busy = $state(false);
	let error = $state<string | null>(null);
	let renameButton = $state<HTMLButtonElement | null>(null);
	let renameInput = $state<HTMLInputElement | null>(null);

	const message = $derived(`Hello from ${topic.name}`);
	const snippet = $derived(`export WHSP_PUB_KEY=${topic.public_key}\nwhsp pub "${message}"`);
	const secretId = $derived(`secret-${topic.topic_id}`);
	const tab =
		'flex items-center gap-1.5 border-b-2 border-transparent px-3 py-1.5 text-fg-muted outline-none hover:text-fg focus-visible:ring-1 focus-visible:ring-phosphor focus-visible:ring-inset data-[state=active]:border-phosphor data-[state=active]:text-fg';
	const added = $derived(
		new Date(topic.created_at_ms).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })
	);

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

	async function toggleMuted() {
		// The button stays enabled while it saves, so a keyboard press keeps its focus; a press meanwhile does nothing.
		if (busy) return;
		busy = true;
		error = null;
		try {
			await session.setTopicMuted(topic.topic_id, !topic.muted);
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
	data-muted={topic.muted}
	class="border border-t-2 border-hairline border-t-hairline-strong bg-surface transition-[border-color,box-shadow] focus-within:border-t-phosphor hover:border-t-phosphor data-[muted=true]:border-dashed"
>
	<header class="flex items-center justify-between gap-3 border-b border-dashed border-hairline px-4 py-3">
		{#if renaming}
			<form class="flex flex-1 flex-wrap items-center gap-2" onsubmit={rename}>
				<Label for={`rename-${topic.topic_id}`} class="sr-only">New name for {topic.name}</Label>
				<Input
					id={`rename-${topic.topic_id}`}
					bind:ref={renameInput}
					bind:value={newName}
					autocomplete="off"
					class="max-w-xs flex-1"
					onkeydown={cancelOnEscape}
				/>
				<Button type="submit" disabled={busy}>Save</Button>
				<Button variant="ghost" onclick={stopRename}>Cancel</Button>
			</form>
		{:else}
			<div class="flex min-w-0 items-center gap-3">
				<span
					class={[
						'flex size-9 shrink-0 items-center justify-center border',
						topic.muted
							? 'border-hairline-strong bg-elevated text-fg-muted'
							: 'border-phosphor/40 bg-phosphor-muted text-phosphor'
					]}
					aria-hidden="true"
				>
					{#if topic.muted}<BellOff class="size-4" strokeWidth={1.5} />{:else}<Terminal
							class="size-4"
							strokeWidth={1.5}
						/>{/if}
				</span>
				<div class="min-w-0">
					<h2
						id={`name-${topic.topic_id}`}
						class={['truncate text-base font-semibold', topic.muted && 'text-fg-muted']}
					>
						{topic.name}
					</h2>
					<p class="text-xs text-fg-muted">
						added {added}{#if topic.muted}<span data-testid="muted-label"> · muted</span>{/if}
					</p>
				</div>
			</div>
			<div class="flex shrink-0 gap-1">
				<Button
					variant="ghost"
					size="icon"
					onclick={toggleMuted}
					disabled={!session.editable}
					aria-busy={busy}
					aria-pressed={topic.muted}
					aria-label={`Mute ${topic.name}`}
					title={topic.muted
						? 'Unmute: whsp sub with no topic reads it again'
						: 'Mute: whsp sub with no topic leaves it out'}
				>
					{#if topic.muted}<BellOff strokeWidth={1.5} aria-hidden="true" />{:else}<Bell
							strokeWidth={1.5}
							aria-hidden="true"
						/>{/if}
				</Button>
				<Button
					bind:ref={renameButton}
					variant="ghost"
					size="icon"
					onclick={startRename}
					disabled={!session.editable}
					aria-label={`Rename ${topic.name}`}
					title="Rename"
				>
					<Pencil strokeWidth={1.5} aria-hidden="true" />
				</Button>
				<AlertDialog.Root bind:open={confirming}>
					<Button
						variant="ghost"
						size="icon"
						onclick={() => (confirming = true)}
						disabled={!session.editable}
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

	<dl class="grid grid-cols-[minmax(0,1fr)] gap-x-6 gap-y-4 p-4 text-xs sm:grid-cols-[8.5rem_minmax(0,1fr)]">
		<dt class="pt-2 tracking-widest text-fg-muted uppercase">Topic id</dt>
		<dd class="min-w-0"><KeyField value={topic.topic_id} copyLabel={`Copy topic id of ${topic.name}`} /></dd>

		<dt class="pt-2 tracking-widest text-fg-muted uppercase">
			Publish key <span class="block font-sans tracking-normal normal-case">can send, can’t read</span>
		</dt>
		<dd class="min-w-0">
			<KeyField
				value={topic.public_key}
				copyLabel={`Copy publish key of ${topic.name}`}
				tone="accent"
				testid="publish-key"
			/>
		</dd>

		<dt class="pt-2 tracking-widest text-fg-muted uppercase">
			Send <span class="block font-sans tracking-normal normal-case">from a script, or a test from here</span>
		</dt>
		<dd class="min-w-0">
			<!-- Two ways to send, one at a time: the terminal by default, the browser form only when asked for. -->
			<Tabs.Root bind:value={sendWay} class="border border-hairline bg-canvas">
				<div class="flex items-stretch justify-between border-b border-dashed border-hairline">
					<Tabs.List class="flex" aria-label={`Ways to send to ${topic.name}`}>
						<Tabs.Trigger value="terminal" class={tab}>
							<Terminal class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
							Terminal
						</Tabs.Trigger>
						<Tabs.Trigger value="browser" class={tab}>
							<Send class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
							Test from here
						</Tabs.Trigger>
					</Tabs.List>
					{#if sendWay === 'terminal'}
						<CopyButton value={snippet} label={`Copy the whsp pub lines for ${topic.name}`} attached />
					{/if}
				</div>
				<Tabs.Content value="terminal" class="outline-none focus-visible:ring-1 focus-visible:ring-phosphor">
					<pre class="px-3 py-2 break-all whitespace-pre-wrap"><code
							><span class="text-fg-muted" aria-hidden="true">$ </span>export WHSP_PUB_KEY=<span class="text-phosphor"
								>{topic.public_key}</span
							>
<span class="text-fg-muted" aria-hidden="true">$ </span>whsp pub "{message}"</code
						></pre>
				</Tabs.Content>
				<Tabs.Content value="browser" class="p-3 outline-none focus-visible:ring-1 focus-visible:ring-phosphor">
					<SendForm {session} {topic} />
				</Tabs.Content>
			</Tabs.Root>
		</dd>

		<dt class="pt-2 tracking-widest text-fg-muted uppercase">Secret key</dt>
		<dd class="grid min-w-0 gap-2">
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
			<div id={secretId} hidden={!revealed} class="grid gap-2 border-l-2 border-warning pl-3">
				{#if revealed}
					<p class="flex items-start gap-2 font-sans text-fg-muted">
						<TriangleAlert class="mt-px size-3.5 shrink-0 text-warning" strokeWidth={1.5} aria-hidden="true" />
						It opens every message on this topic. Give it only to devices that should read them.
					</p>
					<KeyField value={topic.private_key} copyLabel={`Copy secret key of ${topic.name}`} testid="secret-key" />
				{/if}
			</div>
		</dd>
	</dl>
	{#if error !== null}
		<div class="px-4 pb-4"><FormAlert message={error} /></div>
	{/if}
</article>
