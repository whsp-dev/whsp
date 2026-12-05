<script lang="ts">
	import ChevronDown from '@lucide/svelte/icons/chevron-down';
	import ChevronUp from '@lucide/svelte/icons/chevron-up';
	import ChevronsDown from '@lucide/svelte/icons/chevrons-down';
	import ChevronsUp from '@lucide/svelte/icons/chevrons-up';
	import ExternalLink from '@lucide/svelte/icons/external-link';
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import Trash from '@lucide/svelte/icons/trash-2';
	import { Button } from '$lib/components/ui/button';
	import { priorityLabel, priorityLevel } from '$lib/app/compose';
	import type { InboxMessage } from '$lib/app/feed.svelte';
	import { LINK_REL, safeLink } from '$lib/app/links';
	import { dateLocale } from '$lib/i18n';
	import { m } from '$lib/paraglide/messages';
	import FormAlert from './FormAlert.svelte';

	// One message, as the sender wrote it and the relay keeps it. The title and body are text, never HTML: Svelte escapes them, and
	// the body keeps its line breaks. Only an http or https URL becomes a link; anything else is shown as the text it is.
	let {
		message,
		topicName,
		deleting,
		error,
		ondelete,
		ref = $bindable()
	}: {
		message: InboxMessage;
		topicName: string;
		deleting: boolean;
		error: string | null;
		ondelete: () => void;
		ref?: HTMLElement | null | undefined;
	} = $props();

	const payload = $derived(message.payload);
	const label = $derived(payload.title ?? summary(payload.body));
	const click = $derived(safeLink(payload.click_url));
	const level = $derived(priorityLabel(message.priority));
	const icon = $derived(
		[ChevronsDown, ChevronDown, null, ChevronUp, ChevronsUp][priorityLevel(message.priority) - 1] ?? null
	);
	const at = $derived(new Date(message.createdAtMs));

	function summary(body: string): string {
		const line = body.split('\n', 1)[0] ?? '';
		return line.length > 60 ? `${line.slice(0, 59)}…` : line;
	}

	function shortTime(date: Date): string {
		const today = new Date();
		const sameDay = date.toDateString() === today.toDateString();
		return date.toLocaleString(
			dateLocale(),
			sameDay
				? { hour: '2-digit', minute: '2-digit' }
				: { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }
		);
	}
</script>

<article
	bind:this={ref}
	tabindex="-1"
	aria-label={label}
	data-priority={message.priority}
	data-testid="message"
	class="grid grid-cols-[minmax(0,1fr)] gap-3 border border-l-2 border-hairline bg-surface px-4 py-3 outline-none focus-visible:ring-1 focus-visible:ring-phosphor data-[priority='1']:border-l-prio-1 data-[priority='2']:border-l-prio-2 data-[priority='3']:border-l-hairline-strong data-[priority='4']:border-l-prio-4 data-[priority='5']:border-l-prio-5"
>
	<header class="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-fg-muted">
		<span class="max-w-[14rem] truncate border border-hairline px-1.5 py-0.5 text-fg" data-testid="message-topic">
			{topicName}
		</span>
		{#if icon !== null}
			{@const Icon = icon}
			<span class="flex items-center gap-1" data-testid="message-priority">
				<Icon
					class="size-3.5 {message.priority >= 4 ? 'text-prio-5' : 'text-fg-subtle'}"
					strokeWidth={1.5}
					aria-hidden="true"
				/>
				<span>{level}</span>
			</span>
		{/if}
		<time datetime={at.toISOString()} title={at.toLocaleString(dateLocale())} class="ml-auto">{shortTime(at)}</time>
	</header>

	<div class="grid grid-cols-[minmax(0,1fr)] gap-1 font-sans">
		{#if payload.title !== null}
			<h3 class="text-sm font-semibold wrap-anywhere text-fg">{payload.title}</h3>
			<p class="text-sm wrap-anywhere whitespace-pre-wrap text-fg-muted" data-testid="message-body">{payload.body}</p>
		{:else}
			<p class="text-sm wrap-anywhere whitespace-pre-wrap text-fg" data-testid="message-body">
				{payload.body}
			</p>
		{/if}
	</div>

	{#if payload.tags.length > 0}
		<ul class="flex flex-wrap gap-1.5" aria-label={m.message_tags_label()}>
			{#each payload.tags as tag, i (i)}
				<li class="border border-hairline bg-elevated px-1.5 py-0.5 text-xs text-fg-muted">#{tag}</li>
			{/each}
		</ul>
	{/if}

	{#if payload.click_url !== null || payload.actions.length > 0}
		<div class="flex flex-wrap items-center gap-2 text-xs">
			{#if payload.click_url !== null}
				{#if click !== null}
					<!-- eslint-disable svelte/no-navigation-without-resolve -- A sender's link out of the app, checked by safeLink. -->
					<a
						class="inline-flex min-w-0 items-center gap-1 break-all link-quiet"
						href={click}
						target="_blank"
						rel={LINK_REL}
					>
						<ExternalLink class="size-3.5 shrink-0" strokeWidth={1.5} aria-hidden="true" />
						{click}
					</a>
					<!-- eslint-enable svelte/no-navigation-without-resolve -->
				{:else}
					<span class="break-all text-fg-muted" data-testid="unsafe-link">{payload.click_url}</span>
				{/if}
			{/if}
			{#each payload.actions as action, i (i)}
				{@const target = safeLink(action.url)}
				{#if target !== null}
					<Button variant="outline" size="xs" href={target} target="_blank" rel={LINK_REL}>
						{action.label}
						<ExternalLink strokeWidth={1.5} aria-hidden="true" />
					</Button>
				{:else}
					<span
						class="border border-dashed border-hairline px-1.5 py-0.5 break-all text-fg-muted"
						data-testid="unsafe-link"
					>
						{action.label}: {action.url}
					</span>
				{/if}
			{/each}
		</div>
	{/if}

	<footer class="flex items-center justify-end">
		<Button
			variant="ghost"
			size="xs"
			aria-label={m.message_delete_label({ title: label })}
			aria-disabled={deleting}
			onclick={() => {
				if (!deleting) ondelete();
			}}
		>
			{#if deleting}
				<LoaderCircle class="motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />
			{:else}
				<Trash strokeWidth={1.5} aria-hidden="true" />
			{/if}
			{m.message_delete()}
		</Button>
	</footer>
	<FormAlert message={error} />
</article>
