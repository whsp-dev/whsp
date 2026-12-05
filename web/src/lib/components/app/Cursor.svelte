<script lang="ts">
	import { cn } from '$lib/utils';

	// The block cursor where text ends like a terminal's: the app's page headings, the landing's headline and its demo terminal.
	// Sized in em, so it keeps its shape at any text size: half an em wide, 0.9em tall and nudged 0.1em below the baseline. It
	// blinks only where motion is welcome. [gap] puts it a little after the text, as after a heading; a terminal prompt, which
	// already ends in a space, leaves it out.
	let { gap = false, class: className }: { gap?: boolean; class?: string } = $props();
</script>

<span
	class={cn(
		'inline-block h-[0.9em] w-[0.5em] translate-y-[0.1em] bg-phosphor motion-safe:cursor-blink',
		gap && 'ml-1',
		className
	)}
	aria-hidden="true"
></span>
