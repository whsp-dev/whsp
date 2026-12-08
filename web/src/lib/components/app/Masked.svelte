<script lang="ts">
	// What stands for a hidden secret's rest (a webhook URL's token): dots to the eye, [label] ("URL hidden") to a screen reader,
	// which would otherwise read each dot.
	let { dots, label }: { dots: string; label: string } = $props();
</script>

<span class="text-fg-muted" aria-hidden="true">{dots}</span><span class="sr-only">{label}</span>
