<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import Bell from '@lucide/svelte/icons/bell';
	import BellOff from '@lucide/svelte/icons/bell-off';
	import Eye from '@lucide/svelte/icons/eye';
	import EyeOff from '@lucide/svelte/icons/eye-off';
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import Pencil from '@lucide/svelte/icons/pencil';
	import Send from '@lucide/svelte/icons/send';
	import Terminal from '@lucide/svelte/icons/terminal';
	import Trash from '@lucide/svelte/icons/trash-2';
	import TriangleAlert from '@lucide/svelte/icons/triangle-alert';
	import { tick } from 'svelte';
	import { Tabs } from 'bits-ui';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import * as AlertDialog from '$lib/components/ui/alert-dialog';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { errorMessage, isAboutTopicName } from '$lib/app/messages';
	import type { Session } from '$lib/app/session.svelte';
	import type { VaultTopic } from '$lib/crypto';
	import { dateLocale } from '$lib/i18n';
	import { atLeast } from '$lib/app/busy';
	import { m } from '$lib/paraglide/messages';
	import CopyButton from './CopyButton.svelte';
	import FieldHint from './FieldHint.svelte';
	import FormAlert from './FormAlert.svelte';
	import KeyField from './KeyField.svelte';
	import SendForm from './SendForm.svelte';

	// One topic: what a publisher needs (the topic id, the publish key, and two ways to send: the `whsp pub` lines for a script, or
	// a test from this browser), the secret key behind a reveal, and mute, rename and delete. A vault a newer whsp wrote is only read here, so those three are off for it ([Session.editable]).
	// [maxTtlSeconds] is the longest this server keeps a message, which the send form offers lifetimes up to.
	let {
		topic,
		session,
		maxTtlSeconds,
		ondeleted
	}: { topic: VaultTopic; session: Session; maxTtlSeconds: number; ondeleted: () => void } = $props();

	let renaming = $state(false);
	let newName = $state('');
	let revealed = $state(false);
	let sendWay = $state<'terminal' | 'browser'>('terminal');
	let confirming = $state(false);
	/** The action saving now, if any: its button shows a spinner and the others wait. */
	let working = $state<'rename' | 'mute' | 'delete' | null>(null);
	const busy = $derived(working !== null);
	let error = $state<string | null>(null);
	let nameError = $state<string | null>(null);
	let renameButton = $state<HTMLButtonElement | null>(null);
	let renameInput = $state<HTMLInputElement | null>(null);

	const message = $derived(m.topic_example_message({ name: topic.name }));
	// One line with the key in it, not an exported variable: a second topic's export would quietly replace the first's.
	const snippet = $derived(`whsp pub --pub ${topic.public_key} "${message}"`);
	const secretId = $derived(`secret-${topic.topic_id}`);
	const tab =
		'flex items-center gap-1.5 border-b-2 border-transparent px-3 py-1.5 text-fg-muted outline-none hover:text-fg focus-visible:ring-1 focus-visible:ring-phosphor focus-visible:ring-inset data-[state=active]:border-phosphor data-[state=active]:text-fg';
	const added = $derived(
		new Date(topic.created_at_ms).toLocaleDateString(dateLocale(), { day: 'numeric', month: 'short', year: 'numeric' })
	);

	async function startRename() {
		newName = topic.name;
		error = null;
		nameError = null;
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
		working = 'rename';
		error = null;
		nameError = null;
		try {
			await atLeast(session.renameTopic(topic.topic_id, newName));
			await stopRename();
		} catch (caught) {
			if (isAboutTopicName(caught)) nameError = errorMessage(caught, 'vault');
			else error = errorMessage(caught, 'vault');
		} finally {
			working = null;
		}
	}

	async function toggleMuted() {
		// The button stays enabled while it saves, so a keyboard press keeps its focus; a press meanwhile does nothing.
		if (busy) return;
		working = 'mute';
		error = null;
		try {
			// No minimum here: the bell itself flips as soon as it's saved, which is the feedback, and a quick second press
			// (muting by mistake, then unmuting) must not be ignored while a spinner shows.
			await session.setTopicMuted(topic.topic_id, !topic.muted);
		} catch (caught) {
			error = errorMessage(caught, 'vault');
		} finally {
			working = null;
		}
	}

	async function remove() {
		working = 'delete';
		error = null;
		try {
			await atLeast(session.deleteTopic(topic.topic_id));
			confirming = false;
			ondeleted();
		} catch (caught) {
			confirming = false;
			error = errorMessage(caught, 'vault');
		} finally {
			working = null;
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
				<Label for={`rename-${topic.topic_id}`} class="sr-only">{m.topic_rename_label({ name: topic.name })}</Label>
				<Input
					id={`rename-${topic.topic_id}`}
					bind:ref={renameInput}
					bind:value={newName}
					autocomplete="off"
					class="max-w-xs flex-1"
					onkeydown={cancelOnEscape}
					aria-invalid={nameError !== null}
					aria-describedby={nameError !== null ? `rename-${topic.topic_id}-error` : undefined}
				/>
				<Button type="submit" disabled={busy}>
					{#if working === 'rename'}<LoaderCircle
							class="motion-safe:animate-spin"
							strokeWidth={1.5}
							aria-hidden="true"
						/>{/if}
					{m.topic_rename_save()}
				</Button>
				<Button variant="ghost" onclick={stopRename}>{m.topic_rename_cancel()}</Button>
				{#if nameError !== null}
					<FieldHint id={`rename-${topic.topic_id}-error`} danger class="-mt-0.5 basis-full">{nameError}</FieldHint>
				{/if}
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
						{#if topic.muted}
							<ParaglideMessage message={m.topic_added_muted} inputs={{ date: added }}>
								{#snippet muted({ children }: Markup)}<span data-testid="muted-label">
										{@render children?.()}
									</span>{/snippet}
							</ParaglideMessage>
						{:else}
							{m.topic_added({ date: added })}
						{/if}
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
					aria-label={m.topic_mute_label({ name: topic.name })}
					title={topic.muted
						? m.topic_unmute_hint({ command: 'whsp sub' })
						: m.topic_mute_hint({ command: 'whsp sub' })}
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
					aria-label={m.topic_rename_button_label({ name: topic.name })}
					title={m.topic_rename_hint()}
				>
					<Pencil strokeWidth={1.5} aria-hidden="true" />
				</Button>
				<AlertDialog.Root bind:open={confirming}>
					<Button
						variant="ghost"
						size="icon"
						onclick={() => (confirming = true)}
						disabled={!session.editable}
						aria-label={m.topic_delete_button_label({ name: topic.name })}
						title={m.topic_delete_hint()}
						class="hover:text-danger"
						aria-busy={working === 'delete'}
					>
						{#if working === 'delete'}
							<LoaderCircle class="motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />
						{:else}
							<Trash strokeWidth={1.5} aria-hidden="true" />
						{/if}
					</Button>
					<AlertDialog.Content>
						<AlertDialog.Title class="text-sm font-semibold">
							{m.topic_delete_title({ name: topic.name })}
						</AlertDialog.Title>
						<AlertDialog.Description class="font-sans text-sm text-fg-muted">
							{m.topic_delete_description()}
						</AlertDialog.Description>
						<div class="flex justify-end gap-2">
							<AlertDialog.Cancel>
								{#snippet child({ props })}<Button variant="outline" {...props}>
										{m.topic_delete_keep()}
									</Button>{/snippet}
							</AlertDialog.Cancel>
							<AlertDialog.Action onclick={remove} disabled={busy}>
								{#snippet child({ props })}<Button variant="destructive" {...props}>
										{m.topic_delete_confirm()}
									</Button>{/snippet}
							</AlertDialog.Action>
						</div>
					</AlertDialog.Content>
				</AlertDialog.Root>
			</div>
		{/if}
	</header>

	<dl class="grid grid-cols-[minmax(0,1fr)] gap-x-6 gap-y-4 p-4 text-xs sm:grid-cols-[8.5rem_minmax(0,1fr)]">
		<dt class="pt-2 tracking-widest text-fg-muted uppercase">{m.topic_id_label()}</dt>
		<dd class="min-w-0"><KeyField value={topic.topic_id} copyLabel={m.topic_id_copy({ name: topic.name })} /></dd>

		<dt class="pt-2 tracking-widest text-fg-muted uppercase">
			{m.topic_publish_key_label()}
			<span class="block font-sans tracking-normal text-fg-quiet normal-case">{m.topic_publish_key_note()}</span>
		</dt>
		<dd class="min-w-0">
			<KeyField
				value={topic.public_key}
				copyLabel={m.topic_publish_key_copy({ name: topic.name })}
				tone="accent"
				testid="publish-key"
			/>
		</dd>

		<dt class="pt-2 tracking-widest text-fg-muted uppercase">
			{m.topic_send_label()}
			<span class="block font-sans tracking-normal text-fg-quiet normal-case">{m.topic_send_note()}</span>
		</dt>
		<dd class="min-w-0">
			<!-- Two ways to send, one at a time: the terminal by default, the browser form only when asked for. -->
			<Tabs.Root bind:value={sendWay} class="border border-hairline bg-canvas">
				<div class="flex items-stretch justify-between border-b border-dashed border-hairline">
					<Tabs.List class="flex" aria-label={m.topic_send_ways({ name: topic.name })}>
						<Tabs.Trigger value="terminal" class={tab}>
							<Terminal class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
							{m.topic_send_terminal()}
						</Tabs.Trigger>
						<Tabs.Trigger value="browser" class={tab}>
							<Send class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
							{m.topic_send_browser()}
						</Tabs.Trigger>
					</Tabs.List>
					{#if sendWay === 'terminal'}
						<CopyButton value={snippet} label={m.topic_send_copy({ command: 'whsp pub', name: topic.name })} attached />
					{/if}
				</div>
				<Tabs.Content value="terminal" class="outline-none focus-visible:ring-1 focus-visible:ring-phosphor">
					<pre class="px-3 py-2 break-all whitespace-pre-wrap"><code
							><span class="text-fg-muted" aria-hidden="true">$ </span>whsp pub --pub <span class="text-phosphor"
								>{topic.public_key}</span
							> "{message}"</code
						></pre>
				</Tabs.Content>
				<Tabs.Content value="browser" class="p-3 outline-none focus-visible:ring-1 focus-visible:ring-phosphor">
					<SendForm {session} {topic} {maxTtlSeconds} />
				</Tabs.Content>
			</Tabs.Root>
		</dd>

		<dt class="pt-2 tracking-widest text-fg-muted uppercase">{m.topic_secret_key_label()}</dt>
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
				{revealed ? m.topic_secret_hide() : m.topic_secret_reveal()}
			</Button>
			<div id={secretId} hidden={!revealed} class="grid gap-2 border-l-2 border-warning pl-3">
				{#if revealed}
					<FieldHint class="flex items-start gap-2">
						<TriangleAlert class="mt-px size-3.5 shrink-0 text-warning" strokeWidth={1.5} aria-hidden="true" />
						{m.topic_secret_warning()}
					</FieldHint>
					<KeyField
						value={topic.private_key}
						copyLabel={m.topic_secret_copy({ name: topic.name })}
						testid="secret-key"
					/>
				{/if}
			</div>
		</dd>
	</dl>
	{#if error !== null}
		<div class="px-4 pb-4"><FormAlert message={error} /></div>
	{/if}
</article>
