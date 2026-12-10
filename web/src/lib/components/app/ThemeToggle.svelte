<script lang="ts">
	import Monitor from '@lucide/svelte/icons/monitor';
	import Moon from '@lucide/svelte/icons/moon';
	import Sun from '@lucide/svelte/icons/sun';
	import { m } from '$lib/paraglide/messages';
	import { theme, type ThemeChoice } from '$lib/theme.svelte';

	// System, light or dark as three radios: one Tab stop, arrows move between them, and each says which it is. Each radio is
	// invisible over its icon, so a click anywhere on the icon is a click on the radio.
	const options = [
		{ value: 'system', label: m.app_theme_system, icon: Monitor },
		{ value: 'light', label: m.app_theme_light, icon: Sun },
		{ value: 'dark', label: m.app_theme_dark, icon: Moon }
	] as const satisfies readonly { value: ThemeChoice; label: () => string; icon: unknown }[];
</script>

<div role="radiogroup" aria-label={m.app_theme_label()} class="flex border border-hairline">
	{#each options as option (option.value)}
		<label
			title={option.label()}
			class="relative grid size-7.5 cursor-pointer place-items-center text-fg-muted hover:text-foreground has-checked:bg-elevated has-checked:text-foreground has-focus-visible:ring-1 has-focus-visible:ring-phosphor"
		>
			<input
				type="radio"
				name="theme"
				value={option.value}
				checked={theme.choice === option.value}
				onchange={() => {
					theme.set(option.value);
				}}
				class="absolute inset-0 m-0 cursor-pointer appearance-none opacity-0"
			/>
			<option.icon class="size-3.5" strokeWidth={1.5} aria-hidden="true" />
			<span class="sr-only">{option.label()}</span>
		</label>
	{/each}
</div>
