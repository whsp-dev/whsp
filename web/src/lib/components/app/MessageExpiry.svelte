<script lang="ts">
	import Hourglass from '@lucide/svelte/icons/hourglass';
	import { dateLocale } from '$lib/i18n';
	import { m } from '$lib/paraglide/messages';

	// When the relay removes a message (design/LANGUAGE.md, Message expiry): an hourglass in the subtle ink and "Expires 14 Dec,
	// 09:00" in the muted one, the full date and time on hover. The app's twin is MessageExpiry.kt, on a message's page.
	let { atMs }: { atMs: number } = $props();

	const at = $derived(new Date(atMs));
	const when = $derived(
		at.toLocaleString(dateLocale(), { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })
	);
</script>

<p class="flex items-center gap-1 text-xs text-fg-muted" data-testid="message-expiry">
	<Hourglass class="size-3.5 shrink-0 text-fg-subtle" strokeWidth={1.5} aria-hidden="true" />
	<time datetime={at.toISOString()} title={at.toLocaleString(dateLocale())}>{m.message_expires({ time: when })}</time>
</p>
