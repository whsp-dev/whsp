<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import Check from '@lucide/svelte/icons/check';
	import LoaderCircle from '@lucide/svelte/icons/loader-circle';
	import Send from '@lucide/svelte/icons/send';
	import { tick } from 'svelte';
	import { prefersReducedMotion } from 'svelte/motion';
	import { fade, fly } from 'svelte/transition';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import { resolve } from '$app/paths';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { PRIORITIES, defaultLifetime, lifetimesUpTo, priorityLabel } from '$lib/app/compose';
	import { errorMessage } from '$lib/app/messages';
	import type { Session } from '$lib/app/session.svelte';
	import { topicKind, WhspProtocol, type VaultTopic } from '$lib/crypto';
	import { atLeast } from '$lib/app/busy';
	import { m } from '$lib/paraglide/messages';
	import FieldHint from './FieldHint.svelte';
	import FormAlert from './FormAlert.svelte';

	// Sends a message to [topic] from this browser, as `whsp pub` would: sealed here with the topic's publish key, so the relay gets
	// only ciphertext, plus the priority and how long to keep it, which it needs to read. It shows up in the inbox like any other.
	// It offers lifetimes up to [maxTtlSeconds], the longest this server keeps one. To a webhook topic it posts the documented JSON
	// to the topic's URL instead, as any app would, and the server seals it as it arrives ([Session.publish]).
	// [sellsPro]: whether the server sells Pro, which a refusal for the plan then suggests.
	let {
		session,
		topic,
		maxTtlSeconds,
		sellsPro = false
	}: { session: Session; topic: VaultTopic; maxTtlSeconds: number; sellsPro?: boolean } = $props();

	const field =
		'w-full min-w-0 border border-hairline-strong bg-subtle px-3 py-1 text-sm caret-phosphor transition-[color,box-shadow,border-color] outline-none focus-visible:border-phosphor focus-visible:ring-1 focus-visible:ring-phosphor disabled:cursor-not-allowed disabled:opacity-50';

	let title = $state('');
	let body = $state('');
	let priority = $state(3);
	let ttl = $state<number>(WhspProtocol.DEFAULT_TTL_SECONDS);
	/** `sending` while it seals and posts, `sent` for a moment after, then `idle` again. */
	let phase = $state<'idle' | 'sending' | 'sent'>('idle');
	let error = $state<string | null>(null);
	/** Whether the last send went through: the line saying so stays until the next one. */
	let sent = $state(false);
	let bodyField = $state<HTMLTextAreaElement | null>(null);
	let settle: ReturnType<typeof setTimeout> | undefined;

	/** How long the button says "Sent" before it's ready again. */
	const SENT_MS = 2000;

	const busy = $derived(phase === 'sending');
	const fadeIn = $derived({ duration: prefersReducedMotion.current ? 0 : 180 });
	const rise = $derived({ y: prefersReducedMotion.current ? 0 : 4, duration: prefersReducedMotion.current ? 0 : 220 });

	$effect(() => () => clearTimeout(settle));

	const id = $derived(topic.topic_id);
	const webhook = $derived(topicKind(topic) === 'webhook');
	const lifetimes = $derived(lifetimesUpTo(maxTtlSeconds));
	const keptFor = $derived(lifetimes.find((option) => option.seconds === ttl)?.label ?? '');

	// Once the server says it keeps less (a day on whsp.dev), a lifetime it doesn't offer becomes the longest it does.
	$effect.pre(() => {
		if (!lifetimes.some((option) => option.seconds === ttl)) ttl = defaultLifetime(maxTtlSeconds);
	});

	async function send(event: SubmitEvent) {
		event.preventDefault();
		if (busy) return;
		clearTimeout(settle);
		phase = 'sending';
		error = null;
		sent = false;
		try {
			const text = body.trimEnd();
			// A send usually takes a few milliseconds: "Sending…" stays the app's minimum, so it reads as a step and not a flicker.
			await atLeast(
				session.publish(id, { title: title.trim() === '' ? null : title.trim(), body: text, priority }, ttl)
			);
			title = '';
			body = '';
			sent = true;
			phase = 'sent';
			settle = setTimeout(() => (phase = 'idle'), SENT_MS);
		} catch (caught) {
			error = errorMessage(caught, webhook ? 'send-webhook' : 'send', { sellsPro });
			phase = 'idle';
		}
		// Ready for the next one.
		if (sent) {
			await tick();
			bodyField?.focus();
		}
	}
</script>

<form class="grid gap-3" onsubmit={send} aria-busy={busy} aria-label={m.send_form_label({ name: topic.name })}>
	<p class="font-sans leading-relaxed text-fg-muted">
		{#if webhook}
			{m.send_intro_webhook({ name: topic.name })}
		{:else}
			<ParaglideMessage message={m.send_intro} inputs={{ name: topic.name, command: 'whsp pub' }}>
				{#snippet code({ children }: Markup)}<code class="font-mono" translate="no">
						{@render children?.()}
					</code>{/snippet}
			</ParaglideMessage>
		{/if}
	</p>
	<div class="grid gap-1.5">
		<Label for={`send-title-${id}`}>
			<ParaglideMessage message={m.send_title_label} inputs={{}}>
				{#snippet hint({ children }: Markup)}<span class="text-fg-muted">{@render children?.()}</span>{/snippet}
			</ParaglideMessage>
		</Label>
		<Input id={`send-title-${id}`} bind:value={title} autocomplete="off" maxlength={200} readonly={busy} />
	</div>
	<div class="grid gap-1.5">
		<Label for={`send-body-${id}`}>{m.send_body_label()}</Label>
		<textarea
			id={`send-body-${id}`}
			bind:this={bodyField}
			bind:value={body}
			class="{field} min-h-20 resize-y py-2 font-sans leading-relaxed"
			required
			readonly={busy}></textarea>
	</div>
	<!-- What most messages leave alone, folded away; the summary says what they are now. -->
	<details class="group border border-dashed border-hairline">
		<summary
			class="cursor-pointer px-3 py-1.5 text-fg-muted outline-none select-none hover:text-fg focus-visible:ring-1 focus-visible:ring-phosphor"
		>
			<ParaglideMessage
				message={m.send_options_summary}
				inputs={{ priority: priorityLabel(priority), lifetime: keptFor }}
			>
				{#snippet value({ children }: Markup)}<span class="text-fg">{@render children?.()}</span>{/snippet}
			</ParaglideMessage>
		</summary>
		<div class="grid gap-3 border-t border-dashed border-hairline p-3 sm:grid-cols-2">
			<div class="grid gap-1.5">
				<Label for={`send-priority-${id}`}>{m.send_priority_label()}</Label>
				<select id={`send-priority-${id}`} class="{field} h-9" bind:value={priority}>
					{#each PRIORITIES as option (option.value)}
						<option value={option.value}>{option.value} · {option.label}</option>
					{/each}
				</select>
			</div>
			<div class="grid gap-1.5">
				<Label for={`send-ttl-${id}`}>{m.send_ttl_label()}</Label>
				<select id={`send-ttl-${id}`} class="{field} h-9" bind:value={ttl}>
					{#each lifetimes as option (option.seconds)}
						<option value={option.seconds}>{option.label}</option>
					{/each}
				</select>
			</div>
			<FieldHint class="sm:col-span-2">{webhook ? m.send_options_note_webhook() : m.send_options_note()}</FieldHint>
		</div>
	</details>
	<div class="flex flex-wrap items-center gap-x-4 gap-y-2">
		<!-- Stays the same size and colour throughout: what changes is its icon and word, which fade from one to the next. -->
		<Button type="submit" class="min-w-28" aria-disabled={busy} data-phase={phase}>
			{#key phase}
				<span class="inline-flex items-center gap-2" in:fade={fadeIn}>
					{#if phase === 'sending'}
						<LoaderCircle class="size-4 motion-safe:animate-spin" strokeWidth={1.5} aria-hidden="true" />
						{m.send_sending()}
					{:else if phase === 'sent'}
						<Check class="size-4" strokeWidth={2} aria-hidden="true" />
						{m.send_sent()}
					{:else}
						<Send class="size-4" strokeWidth={1.5} aria-hidden="true" />
						{m.send_submit()}
					{/if}
				</span>
			{/key}
		</Button>
		<!-- Holds its line even when empty, so what comes and goes here never moves the form. -->
		<p role="status" class="min-h-5 text-fg-muted">
			{#if busy}
				<span in:fade={fadeIn}>{webhook ? m.send_status_sending_webhook() : m.send_status_sending()}</span>
			{:else if sent}
				<span in:fly={rise}>
					<ParaglideMessage message={webhook ? m.send_status_sent_webhook : m.send_status_sent} inputs={{}}>
						{#snippet link({ children }: Markup)}<a class="link-quiet" href={resolve('/app')}>
								{@render children?.()}
							</a>{/snippet}
					</ParaglideMessage>
				</span>
			{/if}
		</p>
	</div>
	<FormAlert message={error} />
</form>
