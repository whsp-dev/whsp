<script lang="ts">
	import Eye from '@lucide/svelte/icons/eye';
	import EyeOff from '@lucide/svelte/icons/eye-off';
	import { Meter } from 'bits-ui';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { passwordStrength } from '$lib/app/password';

	// A password field with a show button. With [strength], a new password: a meter and a hint, which are advice, not rules.
	let {
		id,
		label,
		value = $bindable(''),
		email = '',
		strength = false,
		autocomplete = 'current-password',
		disabled = false
	}: {
		id: string;
		label: string;
		value?: string;
		email?: string;
		strength?: boolean;
		autocomplete?: 'current-password' | 'new-password';
		disabled?: boolean;
	} = $props();

	let shown = $state(false);
	const rating = $derived(passwordStrength(value, email));
	const levelText = $derived(rating.level.replace('-', ' '));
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
		aria-describedby={strength ? `${id}-hint` : undefined}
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
		<span>{shown ? 'Hide' : 'Show'}<span class="sr-only"> password</span></span>
	</button>
	{#if strength}
		<Meter.Root
			value={rating.score}
			min={0}
			max={4}
			aria-label="Password strength"
			aria-valuetext={value === '' ? 'empty' : levelText}
			class="col-span-full h-1 w-full bg-subtle"
		>
			<div class={['h-full transition-[width]', barColour]} style:width={`${(rating.score / 4) * 100}%`}></div>
		</Meter.Root>
		<p id={`${id}-hint`} class="col-span-full font-sans text-xs text-fg-muted">
			{#if value === ''}
				At least 8 characters. Length beats symbols: a few unrelated words work well.
			{:else}
				<span class="font-mono text-fg">{levelText}</span> · {rating.hint}
			{/if}
		</p>
	{/if}
</div>
