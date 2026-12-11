<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import Bell from '@lucide/svelte/icons/bell';
	import BellOff from '@lucide/svelte/icons/bell-off';
	import Check from '@lucide/svelte/icons/check';
	import Blocks from '@lucide/svelte/icons/blocks';
	import Eye from '@lucide/svelte/icons/eye';
	import EyeOff from '@lucide/svelte/icons/eye-off';
	import House from '@lucide/svelte/icons/house';
	import CirclePause from '@lucide/svelte/icons/circle-pause';
	import CloudOff from '@lucide/svelte/icons/cloud-off';
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import Lock from '@lucide/svelte/icons/lock';
	import Pencil from '@lucide/svelte/icons/pencil';
	import RotateCcw from '@lucide/svelte/icons/rotate-ccw';
	import Send from '@lucide/svelte/icons/send';
	import Terminal from '@lucide/svelte/icons/terminal';
	import Trash from '@lucide/svelte/icons/trash-2';
	import TriangleAlert from '@lucide/svelte/icons/triangle-alert';
	import Webhook from '@lucide/svelte/icons/webhook';
	import { tick } from 'svelte';
	import { Tabs } from 'bits-ui';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import { page } from '$app/state';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import Tag from '$lib/components/site/Tag.svelte';
	import { errorMessage, isAboutTopicName } from '$lib/app/messages';
	import type { Session } from '$lib/app/session.svelte';
	import { topicKind, type VaultTopic } from '$lib/crypto';
	import {
		curlLines,
		exampleJson,
		homeAssistantConfig,
		NTFY_TOPIC,
		singleQuoted,
		WEBHOOK_TOKEN_PREFIX,
		newUrlHint,
		webhookUrl,
		webhookUrlShown
	} from '$lib/app/webhook';
	import { dateLocale } from '$lib/i18n';
	import { atLeast } from '$lib/app/busy';
	import { MASK } from '$lib/app/text';
	import { m } from '$lib/paraglide/messages';
	import ConfirmDialog from './ConfirmDialog.svelte';
	import { SERVICES, serviceUrl } from '$lib/app/services';
	import CopyButton from './CopyButton.svelte';
	import FilterSelect from './FilterSelect.svelte';
	import FieldHint from './FieldHint.svelte';
	import FormAlert from './FormAlert.svelte';
	import KeyField from './KeyField.svelte';
	import Masked from './Masked.svelte';
	import Notice from './Notice.svelte';
	import SendForm from './SendForm.svelte';

	// One topic: what a publisher needs (the topic id, the publish key, and two ways to send: the `whsp pub` lines for a script, or
	// a test from this browser), the secret key behind a reveal, and mute, rename and delete.
	// A webhook topic (design/webhooks.md) has its URL where a sealed one has its publish key, with New URL, and its ways to send
	// are curl, Home Assistant, an app's ntfy settings (the URL as the server, any word as the topic) and a test from here. The badge and the added line say
	// which way the topic receives messages, the same way for both.
	// [maxTtlSeconds] is the longest this server keeps a message, which the send form offers lifetimes up to. Delete asks first;
	// [ondelete] deletes the topic (keeping its card as it is meanwhile) and throws a refusal, and [ondeleted] runs once the confirm
	// has closed, to let the card go and move focus to what takes its place. [paused] is a topic past the plan's topic cap, which the
	// server refuses messages for (`topic_disabled`): greyed out, with why, and no test from here; [maxTopics] is that cap.
	// [sellsPro] is whether the server sells Pro: only then does a paused topic suggest upgrading. [gone] is a topic the server no
	// longer carries (docs/PROTOCOL.md §3, Sync): drawn as paused is, with why, and no test from here; it wins over paused.
	let {
		topic,
		session,
		maxTtlSeconds,
		paused = false,
		gone = false,
		maxTopics = 0,
		sellsPro = false,
		ondelete,
		ondeleted,
		ref = $bindable()
	}: {
		topic: VaultTopic;
		session: Session;
		maxTtlSeconds: number;
		paused?: boolean;
		gone?: boolean;
		maxTopics?: number;
		sellsPro?: boolean;
		ondelete: () => Promise<void>;
		ondeleted: () => void;
		ref?: HTMLElement | null | undefined;
	} = $props();

	// Muted, paused or gone: the muted look.
	const quiet = $derived(topic.muted || paused || gone);

	let renaming = $state(false);
	let newName = $state('');
	let revealed = $state(false);
	const kind = $derived(topicKind(topic));
	/** The send tab picked; until one is, the first: the terminal line, or curl for a webhook topic. */
	let picked = $state<string | null>(null);
	/** Whether the webhook URL shows its token, there and in the lines that post to it. */
	let urlRevealed = $state(false);
	/** The service the Service tab shows, by its template's name: the first until another is picked. */
	let serviceName = $state(SERVICES[0]?.template ?? '');
	/** Set once this card made a new URL, until the next action: the hint under New URL says the old one stopped. */
	let rotated = $state(false);
	let confirming = $state(false);
	/** The New URL dialog: the old URL stops at once, so making one when there is a URL to lose is asked first. */
	let confirmingUrl = $state(false);
	/** The action saving now, if any: its button shows a spinner and the others wait. */
	let working = $state<'rename' | 'mute' | 'delete' | 'rotate' | null>(null);
	const busy = $derived(working !== null);
	let error = $state<string | null>(null);
	/** Why the last delete or new URL was refused, shown in its confirm. */
	let confirmError = $state<string | null>(null);
	let nameError = $state<string | null>(null);
	let renameButton = $state<HTMLButtonElement | null>(null);
	let renameInput = $state<HTMLInputElement | null>(null);

	const message = $derived(m.topic_example_message({ name: topic.name }));
	// One line with the key in it, not an exported variable: a second topic's export would quietly replace the first's.
	const snippet = $derived(`whsp pub --pub ${topic.public_key} "${message}"`);
	const secretId = $derived(`secret-${topic.topic_id}`);
	const origin = $derived(page.url.origin);
	const hookToken = $derived(topic.webhook_token ?? null);
	const hookUrl = $derived(hookToken === null ? null : webhookUrl(origin, hookToken));
	/** Whether this browser can send a test: not to a webhook topic with no URL, which has nowhere to post it (as in the app). */
	const testable = $derived(kind !== 'webhook' || hookUrl !== null);
	const sendWay = $derived(
		picked !== null && (picked !== 'browser' || testable) ? picked : kind === 'webhook' ? 'curl' : 'terminal'
	);
	// What the lines show of the URL while it's concealed: its start and the token's prefix, then a few dots (Masked), which a
	// screen reader hears as "URL hidden".
	const concealed = $derived(hookUrl === null || !urlRevealed);
	const urlStart = $derived(webhookUrl(origin, WEBHOOK_TOKEN_PREFIX));
	const dots = MASK.slice(0, 4);
	// Home Assistant's settings as shown, cut where the dots go while the URL is concealed.
	const homeAssistantShown = $derived.by((): [string, string] => {
		if (!concealed) return [homeAssistantConfig(topic.name, hookUrl ?? ''), ''];
		const [before = '', after = ''] = homeAssistantConfig(topic.name, urlStart + dots).split(dots);
		return [before, after];
	});
	const service = $derived(SERVICES.find((s) => s.template === serviceName) ?? SERVICES[0]);
	const json = $derived(exampleJson(message, m.topic_webhook_example_body()));
	const curl = $derived(curlLines(hookUrl ?? '', json));
	const homeAssistant = $derived(homeAssistantConfig(topic.name, hookUrl ?? ''));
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

	/** New URL: asks first while the topic has a URL to lose; with none on this device there is nothing to lose. */
	function askNewUrl() {
		if (hookUrl === null) void newUrl();
		else {
			confirmError = null;
			confirmingUrl = true;
		}
	}

	/** Makes a new URL: asked in its confirm, a refusal shows there; with nothing to lose, under the card. */
	async function newUrl() {
		if (busy) return;
		working = 'rotate';
		error = null;
		confirmError = null;
		rotated = false;
		try {
			await atLeast(session.rotateWebhookToken(topic.topic_id));
			rotated = true;
			urlRevealed = false;
			confirmingUrl = false;
		} catch (caught) {
			if (confirmingUrl) confirmError = errorMessage(caught, 'vault');
			else error = errorMessage(caught, 'vault');
		} finally {
			working = null;
		}
	}

	function askDelete() {
		confirmError = null;
		confirming = true;
	}

	async function remove() {
		if (busy) return;
		working = 'delete';
		error = null;
		confirmError = null;
		try {
			await ondelete();
			confirming = false;
		} catch (caught) {
			confirmError = errorMessage(caught, 'vault');
		} finally {
			working = null;
		}
	}
</script>

<article
	bind:this={ref}
	tabindex="-1"
	aria-labelledby={`name-${topic.topic_id}`}
	data-muted={quiet}
	data-paused={paused}
	data-testid="topic-card"
	class="border border-t-2 border-hairline border-t-hairline-strong bg-surface transition-[border-color,box-shadow] outline-none focus-within:border-t-phosphor hover:border-t-phosphor focus-visible:ring-1 focus-visible:ring-phosphor data-[muted=true]:border-dashed"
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
						/>{:else}<Check strokeWidth={1.5} aria-hidden="true" />{/if}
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
						quiet
							? 'border-hairline-strong bg-elevated text-fg-muted'
							: 'border-phosphor/40 bg-phosphor-muted text-phosphor'
					]}
					aria-hidden="true"
				>
					{#if gone}<CloudOff class="size-4" strokeWidth={1.5} />{:else if paused}<CirclePause
							class="size-4"
							strokeWidth={1.5}
						/>{:else if topic.muted}<BellOff class="size-4" strokeWidth={1.5} />{:else if kind === 'webhook'}<Webhook
							class="size-4"
							strokeWidth={1.5}
						/>{:else}<Lock class="size-4" strokeWidth={1.5} />{/if}
				</span>
				<div class="min-w-0">
					<div class="flex min-w-0 items-center gap-2">
						<h2 id={`name-${topic.topic_id}`} class={['truncate text-base font-semibold', quiet && 'text-fg-muted']}>
							{topic.name}
						</h2>
						<!-- As the app's topic row: gone from the server, or paused by the plan, which the notice below explains. -->
						{#if gone}<Tag class="shrink-0">{m.topic_gone_tag()}</Tag>{:else if paused}<Tag class="shrink-0">
								{m.topic_paused_tag()}
							</Tag>{/if}
					</div>
					<p class="text-xs text-fg-muted">
						<!-- The way the topic receives messages, which can't change: its title says so on hover. -->
						{#snippet way({ children }: Markup)}<span title={m.topic_kind_fixed_hint()} data-testid="topic-kind">
								{@render children?.()}
							</span>{/snippet}
						{#snippet muted({ children }: Markup)}<span data-testid="muted-label">
								{@render children?.()}
							</span>{/snippet}
						{#if topic.muted}
							<ParaglideMessage
								message={kind === 'webhook' ? m.topic_added_webhook_muted : m.topic_added_sealed_muted}
								inputs={{ date: added }}
								{way}
								{muted}
							/>
						{:else}
							<ParaglideMessage
								message={kind === 'webhook' ? m.topic_added_webhook : m.topic_added_sealed}
								inputs={{ date: added }}
								{way}
							/>
						{/if}
					</p>
				</div>
			</div>
			<div class="flex shrink-0 gap-1">
				<Button
					variant="ghost"
					size="icon"
					onclick={toggleMuted}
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
					aria-label={m.topic_rename_button_label({ name: topic.name })}
					title={m.topic_rename_hint()}
				>
					<Pencil strokeWidth={1.5} aria-hidden="true" />
				</Button>
				<Button
					variant="ghost"
					size="icon"
					onclick={askDelete}
					aria-label={m.topic_delete_button_label({ name: topic.name })}
					title={m.topic_delete_hint()}
					class="hover:text-danger"
				>
					<Trash strokeWidth={1.5} aria-hidden="true" />
				</Button>
				<ConfirmDialog
					bind:open={confirming}
					title={m.topic_delete_title({ name: topic.name })}
					description={m.topic_delete_description()}
					keep={m.topic_delete_keep()}
					confirm={m.topic_delete_confirm()}
					icon={Trash}
					busy={working === 'delete'}
					error={confirmError}
					onconfirm={remove}
					ondone={ondeleted}
				/>
			</div>
		{/if}
	</header>
	{#if gone}
		<div class="border-b border-dashed border-hairline px-4 py-3">
			<Notice tone="warning" icon={CloudOff} data-testid="topic-gone">{m.topic_gone()}</Notice>
		</div>
	{:else if paused}
		<div class="border-b border-dashed border-hairline px-4 py-3">
			<Notice tone="warning" icon={CirclePause} data-testid="topic-paused">
				{sellsPro ? m.topic_paused({ max: maxTopics }) : m.topic_paused_unsold({ max: maxTopics })}
			</Notice>
		</div>
	{/if}

	<dl class="grid grid-cols-[minmax(0,1fr)] gap-x-6 gap-y-4 p-4 text-xs sm:grid-cols-[8.5rem_minmax(0,1fr)]">
		<dt class="pt-2 tracking-widest text-fg-muted uppercase">{m.topic_id_label()}</dt>
		<dd class="min-w-0"><KeyField value={topic.topic_id} copyLabel={m.topic_id_copy({ name: topic.name })} /></dd>

		{#if kind === 'webhook'}
			<dt class="pt-2 tracking-widest text-fg-muted uppercase">
				{m.topic_webhook_url_label()}
				<span class="block font-sans tracking-normal text-fg-quiet normal-case">{m.topic_webhook_url_note()}</span>
			</dt>
			<dd class="grid min-w-0 gap-2">
				{#if hookUrl !== null}
					<KeyField
						value={hookUrl}
						copyLabel={m.topic_webhook_url_copy({ name: topic.name })}
						testid="webhook-url"
						conceal={{
							from: webhookUrlShown(origin),
							reveal: m.topic_webhook_url_reveal({ name: topic.name }),
							hide: m.topic_webhook_url_hide({ name: topic.name }),
							hidden: m.topic_webhook_url_hidden()
						}}
						bind:revealed={urlRevealed}
					/>
				{/if}
				<div class="flex flex-wrap items-center gap-x-3 gap-y-2">
					<Button
						variant="outline"
						size="sm"
						onclick={askNewUrl}
						aria-busy={working === 'rotate' && !confirmingUrl}
						aria-describedby={`new-url-${topic.topic_id}`}
					>
						{#if working === 'rotate' && !confirmingUrl}
							<LoaderCircle class="motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />
						{:else}
							<RotateCcw strokeWidth={1.5} aria-hidden="true" />
						{/if}
						{m.topic_webhook_new_url()}
					</Button>
					<ConfirmDialog
						bind:open={confirmingUrl}
						title={m.topic_webhook_new_url_title({ name: topic.name })}
						description={m.topic_webhook_new_url_text()}
						keep={m.topic_webhook_new_url_keep()}
						confirm={m.topic_webhook_new_url_confirm()}
						icon={RotateCcw}
						busy={working === 'rotate'}
						error={confirmError}
						destructive={false}
						onconfirm={newUrl}
					/>
					<FieldHint id={`new-url-${topic.topic_id}`} role="status">
						{newUrlHint({ hasUrl: hookUrl !== null, rotated })}
					</FieldHint>
				</div>
			</dd>
		{:else}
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
		{/if}

		<dt class="pt-2 tracking-widest text-fg-muted uppercase">
			{m.topic_send_label()}
			<span class="block font-sans tracking-normal text-fg-quiet normal-case">
				{kind === 'webhook' ? m.topic_send_note_webhook() : m.topic_send_note()}
			</span>
		</dt>
		<dd class="grid min-w-0 gap-2">
			<!-- The ways to send, one at a time: a line for a terminal (or an app's settings) by default, the browser form only when
			asked for. -->
			<Tabs.Root bind:value={() => sendWay, (way) => (picked = way)} class="min-w-0 border border-hairline bg-canvas">
				<div class="flex items-stretch justify-between border-b border-dashed border-hairline">
					<Tabs.List class="flex flex-wrap" aria-label={m.topic_send_ways({ name: topic.name })}>
						{#if kind === 'webhook'}
							<Tabs.Trigger value="curl" class={tab}>
								<Terminal class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
								<span translate="no">curl</span>
							</Tabs.Trigger>
							<Tabs.Trigger value="home-assistant" class={tab}>
								<House class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
								<span translate="no">Home Assistant</span>
							</Tabs.Trigger>
							<Tabs.Trigger value="ntfy" class={tab}>
								<Bell class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
								<span translate="no">ntfy</span>
							</Tabs.Trigger>
							<Tabs.Trigger value="service" class={tab}>
								<Blocks class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
								{m.topic_send_service()}
							</Tabs.Trigger>
						{:else}
							<Tabs.Trigger value="terminal" class={tab}>
								<Terminal class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
								{m.topic_send_terminal()}
							</Tabs.Trigger>
						{/if}
						{#if testable}
							<Tabs.Trigger value="browser" class={tab}>
								<Send class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
								{m.topic_send_browser()}
							</Tabs.Trigger>
						{/if}
					</Tabs.List>
					{#if sendWay === 'terminal'}
						<CopyButton value={snippet} label={m.topic_send_copy({ command: 'whsp pub', name: topic.name })} attached />
					{:else if sendWay === 'curl' && hookUrl !== null}
						<CopyButton value={curl} label={m.topic_send_copy({ command: 'curl', name: topic.name })} attached />
					{:else if sendWay === 'home-assistant' && hookUrl !== null}
						<CopyButton
							value={homeAssistant}
							label={m.topic_send_copy_settings({ app: 'Home Assistant', name: topic.name })}
							attached
						/>
					{/if}
				</div>
				{#if kind === 'webhook'}
					<Tabs.Content value="curl" class="outline-none focus-visible:ring-1 focus-visible:ring-phosphor">
						<pre class="px-3 py-2 break-all whitespace-pre-wrap" data-testid="webhook-curl"><code
								><span class="text-fg-muted" aria-hidden="true">$ </span>curl {#if concealed}{urlStart}<Masked
										{dots}
										label={m.topic_webhook_url_hidden()}
									/>{:else}{hookUrl}{/if} \
  -d <span class="text-phosphor">{singleQuoted(json)}</span></code
							></pre>
					</Tabs.Content>
					<Tabs.Content value="home-assistant" class="outline-none focus-visible:ring-1 focus-visible:ring-phosphor">
						<pre class="px-3 py-2 break-all whitespace-pre-wrap" data-testid="webhook-home-assistant"><code
								>{homeAssistantShown[0]}{#if concealed}<Masked
										{dots}
										label={m.topic_webhook_url_hidden()}
									/>{homeAssistantShown[1]}{/if}</code
							></pre>
					</Tabs.Content>
					<Tabs.Content
						value="ntfy"
						class="grid gap-3 p-3 outline-none focus-visible:ring-1 focus-visible:ring-phosphor"
					>
						<FieldHint>{m.topic_webhook_ntfy_intro()}</FieldHint>
						{#if hookUrl !== null}
							<div class="grid grid-cols-[auto_minmax(0,1fr)] items-center gap-x-3 gap-y-2">
								<span class="text-fg-muted">{m.topic_webhook_ntfy_server()}</span>
								<KeyField
									value={hookUrl}
									copyLabel={m.topic_webhook_ntfy_server_copy({ name: topic.name })}
									testid="webhook-ntfy-server"
									conceal={{
										from: webhookUrlShown(origin),
										reveal: m.topic_webhook_url_reveal({ name: topic.name }),
										hide: m.topic_webhook_url_hide({ name: topic.name }),
										hidden: m.topic_webhook_url_hidden()
									}}
									bind:revealed={urlRevealed}
								/>
								<span class="text-fg-muted">{m.topic_webhook_ntfy_topic()}</span>
								<KeyField
									value={NTFY_TOPIC}
									copyLabel={m.topic_webhook_ntfy_topic_copy({ name: topic.name })}
									testid="webhook-ntfy-topic"
								/>
							</div>
						{/if}
						<FieldHint>{m.topic_webhook_ntfy_note()}</FieldHint>
					</Tabs.Content>
					<Tabs.Content
						value="service"
						class="grid gap-3 p-3 outline-none focus-visible:ring-1 focus-visible:ring-phosphor"
					>
						<FieldHint>{m.topic_service_intro()}</FieldHint>
						<div class="flex flex-wrap items-center gap-x-3 gap-y-1">
							<FilterSelect
								id={`service-${topic.topic_id}`}
								label={m.topic_service_label()}
								bind:value={serviceName}
								options={SERVICES.map((s) => ({ value: s.template, label: s.name, translate: 'no' as const }))}
							/>
							{#if service}<span class="font-sans text-fg-quiet">{service.about()}</span>{/if}
						</div>
						{#if service}
							{#if hookUrl !== null}
								<KeyField
									value={serviceUrl(hookUrl, service)}
									copyLabel={m.topic_service_url_copy({ service: service.name, name: topic.name })}
									testid="webhook-service-url"
									conceal={{
										from: webhookUrlShown(origin),
										tail: serviceUrl('', service).length,
										reveal: m.topic_webhook_url_reveal({ name: topic.name }),
										hide: m.topic_webhook_url_hide({ name: topic.name }),
										hidden: m.topic_webhook_url_hidden()
									}}
									bind:revealed={urlRevealed}
								/>
							{/if}
							<ol class="grid list-decimal gap-1.5 pl-5 font-sans text-fg-muted" data-testid="webhook-service-steps">
								{#each service.steps as step, index (index)}
									<li>
										{#if 'ui' in step}<ParaglideMessage message={step.message} inputs={{ ui: step.ui }}>
												{#snippet ui({ children }: Markup)}<span class="font-medium text-fg" translate="no">
														{@render children?.()}
													</span>{/snippet}
											</ParaglideMessage>{:else}{step.text()}{/if}
									</li>
								{/each}
							</ol>
						{/if}
					</Tabs.Content>
				{:else}
					<Tabs.Content value="terminal" class="outline-none focus-visible:ring-1 focus-visible:ring-phosphor">
						<pre class="px-3 py-2 break-all whitespace-pre-wrap"><code
								><span class="text-fg-muted" aria-hidden="true">$ </span>whsp pub --pub <span class="text-phosphor"
									>{topic.public_key}</span
								> "{message}"</code
							></pre>
					</Tabs.Content>
				{/if}
				{#if testable}
					<Tabs.Content value="browser" class="p-3 outline-none focus-visible:ring-1 focus-visible:ring-phosphor">
						{#if gone}
							<p class="text-sm text-fg-muted">{m.topic_gone_no_test()}</p>
						{:else if paused}
							<p class="text-sm text-fg-muted">{m.topic_paused_no_test()}</p>
						{:else}
							<SendForm {session} {topic} {maxTtlSeconds} {sellsPro} />
						{/if}
					</Tabs.Content>
				{/if}
			</Tabs.Root>
			<!-- The documented shape is what the other ways post; a service's template reads its own JSON instead. -->
			{#if kind === 'webhook' && sendWay !== 'service'}
				<FieldHint>{m.topic_webhook_shape_note()}</FieldHint>
			{/if}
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
