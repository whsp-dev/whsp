<script lang="ts">
	import Tag from '$lib/components/site/Tag.svelte';
	import type { ChangeKind } from '$lib/changelog/changelog';
	import { m } from '$lib/paraglide/messages';

	// A change's kind in the change log: new in phosphor, better and fixed plain.
	let { kind }: { kind: ChangeKind } = $props();

	const labels: Record<ChangeKind, () => string> = {
		new: m.changes_kind_new,
		better: m.changes_kind_better,
		fixed: m.changes_kind_fixed
	};
</script>

<Tag tone={kind === 'new' ? 'now' : 'plain'}>{labels[kind]()}</Tag>
