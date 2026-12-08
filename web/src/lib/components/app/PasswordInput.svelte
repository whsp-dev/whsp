<script lang="ts">
	import type { Markup } from '$lib/i18n';
	import Eye from '@lucide/svelte/icons/eye';
	import EyeOff from '@lucide/svelte/icons/eye-off';
	import { ParaglideMessage } from '@inlang/paraglide-js-svelte';
	import { Meter } from 'bits-ui';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { m } from '$lib/paraglide/messages';
	import FieldHint from './FieldHint.svelte';
	import { PASSWORD_MIN, passwordStrength, type StrengthLevel } from '$lib/app/password';

	// A password field with a show button. With [strength], a new password: a meter and a hint, which are advice, not rules.
	// [error] says why the password won't do, under the field, and marks it invalid.
	let {
		id,
		label,
		value = $bindable(''),
		email = '',
		strength = false,
		autocomplete = 'current-password',
		disabled = false,
		error = null
	}: {
		id: string;
		label: string;
		value?: string;
		email?: string;
		strength?: boolean;
		autocomplete?: 'current-password' | 'new-password';
		disabled?: boolean;
		error?: string | null;
	} = $props();
	const describedBy = $derived(
		[strength ? `${id}-hint` : null, error !== null ? `${id}-error` : null].filter((part) => part !== null).join(' ') ||
			undefined
	);

	let shown = $state(false);
	const rating = $derived(passwordStrength(value, email));
	const levels: Record<StrengthLevel, () => string> = {
		'too-short': m.app_password_level_too_short,
		weak: m.app_password_level_weak,
		fair: m.app_password_level_fair,
		good: m.app_password_level_good,
		strong: m.app_password_level_strong
	};
	const levelText = $derived(levels[rating.level]());
	const barColour = $derived(
		rating.score >= 3
			? 'bg-phosphor'
			: rating.score === 2
				? 'bg-warning'
				: value === ''
					? 'bg-transparent'
					: 'bg-danger'
	);
</script>

<div class="grid grid-cols-[minmax(0,1fr)_auto] items-baseline gap-x-3 gap-y-2">
	<Label for={id}>{label}</Label>
	<Input
		{id}
		bind:value
		type={shown ? 'text' : 'password'}
		{autocomplete}
		{disabled}
		required
		spellcheck={false}
		autocapitalize="off"
		aria-describedby={describedBy}
		aria-invalid={error !== null}
		class="col-span-full"
	/>
	<!-- Shown beside the label, not inside the field, where browsers and password managers put their own icons over it. It
	comes after the field in the page, so Tab goes from the field to it. -->
	<button
		type="button"
		class="col-start-2 row-start-1 flex items-center gap-1.5 text-xs text-fg-muted outline-none hover:text-foreground focus-visible:text-foreground focus-visible:ring-1 focus-visible:ring-phosphor"
		onclick={() => (shown = !shown)}
		aria-pressed={shown}
		aria-controls={id}
	>
		{#if shown}<EyeOff class="size-3.5" strokeWidth={1.5} aria-hidden="true" />{:else}<Eye
				class="size-3.5"
				strokeWidth={1.5}
				aria-hidden="true"
			/>{/if}
		<span>
			{#if shown}
				<ParaglideMessage message={m.app_password_hide} inputs={{}}>
					{#snippet hidden({ children }: Markup)}<span class="sr-only">{@render children?.()}</span>{/snippet}
				</ParaglideMessage>
			{:else}
				<ParaglideMessage message={m.app_password_show} inputs={{}}>
					{#snippet hidden({ children }: Markup)}<span class="sr-only">{@render children?.()}</span>{/snippet}
				</ParaglideMessage>
			{/if}
		</span>
	</button>
	{#if strength}
		<Meter.Root
			value={rating.score}
			min={0}
			max={4}
			aria-label={m.app_password_strength_label()}
			aria-valuetext={value === '' ? m.app_password_strength_empty() : levelText}
			class="col-span-full h-1 w-full bg-subtle"
		>
			<div class={['h-full transition-[width]', barColour]} style:width={`${(rating.score / 4) * 100}%`}></div>
		</Meter.Root>
		<FieldHint id={`${id}-hint`} class="col-span-full">
			{#if value === ''}
				{m.app_password_hint_empty({ min: PASSWORD_MIN })}
			{:else}
				<span class="font-mono text-fg">{levelText}</span>{#if rating.hint !== null}{` · ${rating.hint}`}{/if}
			{/if}
		</FieldHint>
	{/if}
	{#if error !== null}
		<FieldHint id={`${id}-error`} danger class="col-span-full -mt-0.5">{error}</FieldHint>
	{/if}
</div>
