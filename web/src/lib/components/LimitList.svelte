<script lang="ts">
	// A plan's limits as a two-column list between dashed rules, the name muted on the left and the figure on the right: the
	// landing's plan cards (what a plan gives) and the account page's plan (what the account uses of it). [label] names the list.
	let { label, rows }: { label: string; rows: { name: string; value: string }[] } = $props();
</script>

<dl
	aria-label={label}
	class="grid grid-cols-[1fr_auto] gap-x-4 border-y border-dashed border-hairline py-3 font-mono text-xs leading-6"
>
	{#each rows as row (row.name)}
		<dt class="text-fg-muted">{row.name}</dt>
		<dd class="text-right text-fg tabular-nums">{row.value}</dd>
	{/each}
</dl>
