<script lang="ts">
	import CopyButton from '$lib/components/app/CopyButton.svelte';
	import { cn } from '$lib/utils';

	// Commands to copy, in a KeyField's box, each after a phosphor `$` prompt like a terminal's. Lines starting with `#` are comments: shown muted, left
	// out of what Copy puts on the clipboard, as are the prompts. Long lines wrap under their own text rather than scroll, so a
	// phone shows the whole command and the block never needs its own scrollbar.
	let { code, label }: { code: string; label: string } = $props();

	const lines = $derived(
		code.split('\n').map((text) => ({ text, comment: text.trim().startsWith('#'), blank: text.trim() === '' }))
	);
	const commands = $derived(
		lines
			.filter((line) => !line.comment)
			.map((line) => line.text)
			.join('\n')
			.trim()
	);
</script>

<div class="flex min-w-0 items-stretch border border-hairline bg-subtle">
	<pre class="min-w-0 flex-1 px-3 py-2 text-xs leading-relaxed wrap-anywhere whitespace-pre-wrap"><code class="block"
			>{#each lines as line, i (i)}<span
					class={cn('block min-h-[1lh]', line.comment ? 'text-fg-muted' : !line.blank && 'pl-[2ch] -indent-[2ch]')}
					>{#if !line.comment && !line.blank}<span class="mr-[1ch] text-phosphor select-none" aria-hidden="true">$</span
						>{/if}{line.text}</span
				>{/each}</code
		></pre>
	<CopyButton value={commands} {label} attached />
</div>
