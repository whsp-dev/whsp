<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import { onMount } from 'svelte';
	import Cursor from '$lib/components/app/Cursor.svelte';
	import Panel from '$lib/components/app/Panel.svelte';
	import { Button } from '$lib/components/ui/button';
	import { generateTopicKeyPair, open, seal, type TopicKeyPair } from '$lib/crypto';
	import { decodeBase64Url } from '$lib/crypto/base64url';
	import { encodePayload } from '$lib/crypto/models';
	import { m } from '$lib/paraglide/messages';
	import { cropParts, envelopeParts, revealParts, type EnvelopePart, type EnvelopePartKind } from '$lib/site/envelope';
	import { cn } from '$lib/utils';
	import Tag from './Tag.svelte';

	// The hero: a message typed on "your machine" is sealed for real with $lib/crypto (a fresh topic key per topic per visit, the
	// PROTOCOL.md §2 envelope), the relay pane shows only what the relay would get, and "your devices" opens it with the secret key.
	// The network is simulated: nothing leaves the page. It runs once when it comes on screen, then waits for the visitor. With
	// prefers-reduced-motion everything happens at once.

	interface TermLine {
		id: number;
		tone: 'command' | 'muted' | 'ok';
		text: string;
		typing?: boolean;
	}

	interface Note {
		id: number;
		topic: string;
		body: string;
	}

	// [source] names a product and [topic] is a topic's name: both stay as they are in every language.
	const examples = [
		{
			source: 'cron',
			name: m.site_demo_example_backup_name,
			topic: 'backups',
			message: m.site_demo_example_backup_message
		},
		{
			source: 'CI',
			name: m.site_demo_example_deploy_name,
			topic: 'deploys',
			message: m.site_demo_example_deploy_message
		},
		{ source: 'NAS', name: m.site_demo_example_disk_name, topic: 'nas', message: m.site_demo_example_disk_message },
		{
			source: 'Home Assistant',
			name: m.site_demo_example_door_name,
			topic: 'home',
			message: m.site_demo_example_door_message
		}
	] as const;

	const partTone: Record<EnvelopePartKind, string> = {
		header: 'text-warning',
		key: 'bg-phosphor/10 text-phosphor',
		nonce: 'text-fg underline decoration-dotted underline-offset-3',
		ciphertext: 'text-fg-muted',
		tag: 'font-bold text-fg'
	};
	// The [+N B] marker after a cut part: that part's colour, without its tint, underline or weight.
	const markTone: Record<EnvelopePartKind, string> = {
		header: 'text-warning',
		key: 'text-phosphor',
		nonce: 'text-fg',
		ciphertext: 'text-fg-muted',
		tag: 'text-fg'
	};
	const legend: { kind: EnvelopePartKind; label: () => string }[] = [
		{ kind: 'header', label: m.site_demo_legend_header },
		{ kind: 'key', label: m.site_demo_legend_key },
		{ kind: 'nonce', label: m.site_demo_legend_nonce },
		{ kind: 'ciphertext', label: m.site_demo_legend_ciphertext },
		{ kind: 'tag', label: m.site_demo_legend_tag }
	];
	// The relay pane shows the start of the one-time key and the ciphertext, so the hex keeps one size (about four lines) whatever
	// the message; the envelope row above gives the whole size.
	const CROP: Partial<Record<EnvelopePartKind, number>> = { key: 10, ciphertext: 20 };
	// Six lines and the idle prompt: the terminal's height stays put.
	const MAX_LINES = 6;
	const MAX_NOTES = 3;

	let message = $state(m.site_demo_default_message());
	let topic: string = examples[0].topic;
	let lines = $state<TermLine[]>([
		{ id: 0, tone: 'muted', text: `# ${m.site_demo_terminal_hint({ variable: 'WHSP_PUB_KEY' })}` }
	]);
	let live = $state({ machine: false, relay: false, device: false });
	let relay = $state<{ route: string; topicId: string; size: string } | null>(null);
	let parts = $state<EnvelopePart[]>([]);
	let notes = $state<Note[]>([]);
	let pulses = $state({ toRelay: 0, toDevice: 0 });
	let announcement = $state('');
	let idle = $state(true);

	let machinePane: HTMLDivElement | undefined = $state();
	let nextId = 1;
	let alive = true;
	let reducedMotion: MediaQueryList | undefined;
	// eslint-disable-next-line svelte/prefer-svelte-reactivity -- a cache of keys the markup never reads, so nothing to react to
	const topics = new Map<string, Promise<TopicKeyPair>>();
	const utf8 = new TextEncoder();

	const still = () => reducedMotion?.matches ?? false;
	const wait = (ms: number) =>
		new Promise<void>((done) => {
			if (still()) done();
			else setTimeout(done, ms);
		});

	function topicKey(name: string): Promise<TopicKeyPair> {
		let key = topics.get(name);
		if (key === undefined) {
			key = generateTopicKeyPair();
			topics.set(name, key);
		}
		return key;
	}

	function addLine(tone: TermLine['tone'], text: string): TermLine {
		lines.push({ id: nextId++, tone, text });
		if (lines.length > MAX_LINES) lines.splice(0, lines.length - MAX_LINES);
		// The proxy in the array, so later changes to it show.
		return lines[lines.length - 1] ?? { id: -1, tone, text };
	}

	async function typeCommand(text: string) {
		const command = `whsp pub "${text}"`;
		const line = addLine('command', '');
		if (still()) {
			line.text = command;
			return;
		}
		line.typing = true;
		for (let i = 1; i <= command.length && alive; i++) {
			line.text = command.slice(0, i);
			await wait(i < 10 ? 45 : 28);
		}
		await wait(250);
		line.typing = false;
	}

	async function reveal(envelope: Uint8Array<ArrayBuffer>) {
		const whole = cropParts(envelopeParts(envelope), CROP);
		const total = whole.reduce((n, p) => n + p.hex.length, 0);
		if (still()) {
			parts = whole;
			return;
		}
		const started = performance.now();
		const duration = 900;
		await new Promise<void>((done) => {
			const step = (now: number) => {
				const k = Math.min(1, (now - started) / duration);
				parts = revealParts(whole, Math.floor(k * total), Math.random);
				if (k < 1 && alive) requestAnimationFrame(step);
				else done();
			};
			requestAnimationFrame(step);
		});
	}

	async function travel(wire: keyof typeof pulses) {
		if (still()) return;
		pulses[wire]++;
		await wait(600);
	}

	async function run(text: string, topicName: string) {
		live = { machine: true, relay: false, device: false };
		announcement = '';
		await typeCommand(text);
		const key = await topicKey(topicName);
		const payload = { body: text, priority: 3, sent_at_ms: Date.now() };
		const sealed = await seal(key.publicKey, payload);
		const envelope = decodeBase64Url(sealed);
		addLine(
			'muted',
			m.site_demo_sealed({ payload: utf8.encode(encodePayload(payload)).length, envelope: envelope.length })
		);

		await travel('toRelay');
		live.relay = true;
		relay = {
			route: `POST /v1/topics/${key.topicId.slice(0, 8)}…`,
			topicId: key.topicId,
			size: m.site_demo_envelope_size({ bytes: envelope.length, chars: sealed.length })
		};
		await reveal(envelope);
		addLine('ok', '✓ 202 Accepted');

		await travel('toDevice');
		const opened = await open(key.privateKey, key.topicId, sealed);
		live.device = true;
		notes.unshift({ id: nextId++, topic: topicName, body: opened.body });
		if (notes.length > MAX_NOTES) notes.length = MAX_NOTES;
		announcement = m.site_demo_announcement({ count: envelope.length, body: opened.body });
	}

	// One run at a time. A send during a run waits for it to finish, and only the latest waiting send is kept.
	let running = false;
	let queued: { text: string; topic: string } | null = null;

	async function send(text: string, topicName: string) {
		const trimmed = text.trim();
		if (trimmed === '') return;
		if (running) {
			queued = { text: trimmed, topic: topicName };
			return;
		}
		running = true;
		idle = false;
		try {
			await run(trimmed, topicName);
		} catch (error) {
			const reason = window.isSecureContext
				? m.site_demo_failed({ reason: error instanceof Error ? error.name : 'error' })
				: m.site_demo_insecure();
			addLine('muted', reason);
		} finally {
			running = false;
		}
		const next = queued;
		queued = null;
		if (next !== null && alive) await send(next.text, next.topic);
		else idle = true;
	}

	function submit(event: SubmitEvent) {
		event.preventDefault();
		void send(message, topic);
	}

	function tryExample(example: (typeof examples)[number]) {
		topic = example.topic;
		message = example.message();
		void send(message, topic);
	}

	onMount(() => {
		reducedMotion = matchMedia('(prefers-reduced-motion: reduce)');
		const firstRun = new IntersectionObserver(
			(entries) => {
				if (!entries.some((e) => e.isIntersecting)) return;
				firstRun.disconnect();
				void wait(400).then(() => (alive ? send(message, topic) : undefined));
			},
			{ threshold: 0.35 }
		);
		if (machinePane !== undefined) firstRun.observe(machinePane);
		return () => {
			alive = false;
			firstRun.disconnect();
		};
	});
</script>

{#snippet wire(count: number)}
	<div class="relative h-9 lg:h-auto" aria-hidden="true">
		<span
			class="absolute top-0 bottom-0 left-1/2 border-l border-dashed border-hairline-strong lg:top-1/2 lg:right-0 lg:bottom-auto lg:left-0 lg:border-t lg:border-l-0"
		></span>
		{#key count}
			{#if count > 0}
				<span
					class="wire-dot absolute top-0 left-[calc(50%-4px)] size-2 bg-phosphor opacity-0 lg:top-[calc(50%-4px)] lg:left-0"
				></span>
			{/if}
		{/key}
	</div>
{/snippet}

<section id="how" aria-labelledby="how-h">
	<h2 id="how-h" class="sr-only">{m.site_demo_heading()}</h2>
	<div
		class="grid grid-cols-1 lg:grid-cols-[minmax(0,1.2fr)_2rem_minmax(0,1.2fr)_2rem_minmax(0,0.9fr)] lg:items-stretch"
	>
		<Panel
			bind:ref={machinePane}
			label={m.site_demo_machine_label()}
			meta={m.site_demo_machine_meta()}
			active={live.machine}
			labelled
			bodyClass="min-h-44 flex-1 text-xs leading-relaxed"
		>
			<div data-testid="terminal">
				{#each lines as line (line.id)}
					<div
						class={cn(
							'min-h-[1lh] break-words whitespace-pre-wrap',
							line.tone === 'muted' && 'text-fg-muted',
							line.tone === 'ok' && 'text-phosphor'
						)}
					>
						{#if line.tone === 'command'}<span class="mr-[1ch] text-phosphor">
								$
							</span>{/if}{line.text}{#if line.typing}<Cursor />{/if}
					</div>
				{/each}
				{#if idle}
					<div class="min-h-[1lh]" aria-hidden="true">
						<span class="mr-[1ch] text-phosphor">$</span><Cursor />
					</div>
				{/if}
			</div>
			{#snippet footer()}
				<form class="flex items-center py-2 pr-2 pl-4 text-xs" onsubmit={submit}>
					<label for="demo-message" class="whitespace-nowrap text-fg-muted">
						<span aria-hidden="true" translate="no"><span class="text-phosphor">$</span> whsp pub "</span><span
							class="sr-only"
						>
							{m.site_demo_message_label()}
						</span>
					</label>
					<input
						id="demo-message"
						name="message"
						maxlength="120"
						autocomplete="off"
						spellcheck="false"
						bind:value={message}
						class="h-9 min-w-[6ch] flex-1 border-0 border-b border-hairline-strong bg-transparent px-0.5 text-sm text-fg caret-phosphor outline-none focus-visible:border-phosphor"
					/>
					<span class="pr-2 text-fg-muted" aria-hidden="true">"</span>
					<Button type="submit" variant="outline">{m.site_demo_send()} <span aria-hidden="true">↵</span></Button>
				</form>
			{/snippet}
		</Panel>

		{@render wire(pulses.toRelay)}

		<Panel
			label={m.site_demo_relay_label()}
			meta="whsp.dev"
			active={live.relay}
			labelled
			bodyClass="flex-1 text-xs leading-relaxed"
			data-testid="relay"
		>
			<dl class="grid grid-cols-[9ch_minmax(0,1fr)] gap-x-3">
				<dt class="text-fg-muted">{m.site_demo_relay_route()}</dt>
				<dd class="wrap-anywhere" translate="no">{relay?.route ?? 'POST /v1/topics/…'}</dd>
				<dt class="text-fg-muted" translate="no">topic_id</dt>
				<dd class="wrap-anywhere" data-testid="relay-topic">{relay?.topicId ?? '—'}</dd>
				<dt class="text-fg-muted">{m.site_demo_relay_envelope()}</dt>
				<dd class="wrap-anywhere">{relay?.size ?? '—'}</dd>
			</dl>
			<div
				class="mt-3 min-h-[calc(4lh+1rem+2px)] border border-hairline bg-canvas px-3 py-2 wrap-anywhere"
				aria-hidden="true"
				data-testid="envelope-hex"
			>
				{#if parts.length === 0}<span class="text-fg-muted">
						{m.site_demo_waiting()}
					</span>{:else}{#each parts as part, i (i)}<span class={partTone[part.kind]}>
							{part.hex}
						</span>{#if part.elided}<span class={cn(markTone[part.kind], 'whitespace-nowrap')}>
								{m.site_demo_elided({ bytes: part.elided })}
							</span>{/if}{/each}{/if}
			</div>
			<ul class="mt-2 flex flex-wrap gap-x-3 text-fg-muted" aria-hidden="true">
				{#each legend as item (item.kind)}
					<li><span class={partTone[item.kind]} translate="no">3f</span> {item.label()}</li>
				{/each}
			</ul>
			<p class="mt-3 border-t border-dashed border-hairline pt-3 text-fg-muted">
				<ParaglideMessage message={m.site_demo_relay_holds} inputs={{}}>
					{#snippet strong({ children }: Markup)}<b class="font-medium text-fg">{@render children?.()}</b>{/snippet}
				</ParaglideMessage>
			</p>
		</Panel>

		{@render wire(pulses.toDevice)}

		<!-- Side by side, the notes take the row's height rather than set it, and fade out at the bottom when they overflow. -->
		<Panel
			label={m.site_demo_devices_label()}
			meta={m.site_demo_devices_meta()}
			active={live.device}
			labelled
			bodyClass="flex-1 lg:overflow-hidden lg:[contain:size] lg:[mask-image:linear-gradient(to_bottom,black_70%,transparent)]"
		>
			<ul class="grid gap-3" aria-label={m.site_demo_notes_label()} data-testid="device-notes">
				{#each notes as note, i (note.id)}
					<li
						class="grid gap-3 border border-l-2 border-hairline border-l-hairline-strong bg-surface px-4 py-3 duration-500 motion-safe:animate-in motion-safe:fade-in motion-safe:slide-in-from-top-2"
					>
						<div class="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-fg-muted">
							<span class="border border-hairline px-1.5 py-0.5 text-fg">{note.topic}</span>
							<span class="ml-auto">{i === 0 ? m.site_demo_note_now() : m.site_demo_note_earlier()}</span>
						</div>
						<p class="font-sans text-sm wrap-anywhere text-fg">{note.body}</p>
					</li>
				{:else}
					<li class="font-sans text-sm text-fg-muted">{m.site_demo_notes_empty()}</li>
				{/each}
			</ul>
			{#snippet footer()}
				<p class="px-4 py-2 text-xs leading-relaxed text-fg-muted">
					<ParaglideMessage message={m.site_demo_devices_today} inputs={{ command: 'whsp sub' }}>
						{#snippet tag({ children }: Markup)}<Tag tone="now">{@render children?.()}</Tag>{/snippet}
						{#snippet code({ children }: Markup)}<code>{@render children?.()}</code>{/snippet}
					</ParaglideMessage><br />
					<ParaglideMessage message={m.site_demo_devices_soon} inputs={{}}>
						{#snippet tag({ children }: Markup)}<Tag tone="planned">
								{@render children?.()}
							</Tag>{/snippet}
					</ParaglideMessage>
				</p>
			{/snippet}
		</Panel>
	</div>

	<p class="sr-only" role="status">{announcement}</p>

	<div class="mt-4 grid gap-3">
		<div
			class="flex flex-wrap items-center gap-2 text-xs text-fg-muted"
			role="group"
			aria-label={m.site_demo_examples_label()}
		>
			<span aria-hidden="true">{m.site_demo_try()}</span>
			{#each examples as example (example.topic)}
				<Button
					variant="outline"
					size="sm"
					onclick={() => {
						tryExample(example);
					}}
				>
					<span class="text-fg-muted">{example.source}</span>
					{example.name()}
				</Button>
			{/each}
		</div>
		<p class="text-xs leading-relaxed text-fg-muted">
			{m.site_demo_note()}
		</p>
	</div>
</section>

<style>
	/* The packet crossing a wire: down between stacked panes, across between side-by-side ones. */
	.wire-dot {
		animation: travel-down 0.6s ease-in-out;
	}
	@media (min-width: 64rem) {
		.wire-dot {
			animation-name: travel-across;
		}
	}
	@media (prefers-reduced-motion: reduce) {
		.wire-dot {
			animation: none;
		}
	}
	@keyframes travel-down {
		from {
			top: 0;
			opacity: 1;
		}
		to {
			top: calc(100% - 8px);
			opacity: 1;
		}
	}
	@keyframes travel-across {
		from {
			left: 0;
			opacity: 1;
		}
		to {
			left: calc(100% - 8px);
			opacity: 1;
		}
	}
</style>
