<script lang="ts">
	import Download from '@lucide/svelte/icons/download';
	import { onMount } from 'svelte';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { CONFIRM_CHARS, confirmsRecoveryKey, recoveryKeyFile, recoveryKeyFileName } from '$lib/app/recoveryKey';
	import CopyButton from './CopyButton.svelte';
	import FormAlert from './FormAlert.svelte';
	import Panel from './Panel.svelte';

	// The recovery key, shown this once. The person copies or downloads it and types its end back before going on; until then,
	// closing the tab asks first.
	let { email, recoveryKey, onconfirmed }: { email: string; recoveryKey: string; onconfirmed: () => void } = $props();

	let typed = $state('');
	let error = $state<string | null>(null);
	let confirmed = false;

	function download() {
		const text = recoveryKeyFile(email, recoveryKey, location.origin, Date.now());
		const url = URL.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }));
		const link = document.createElement('a');
		link.href = url;
		link.download = recoveryKeyFileName(email);
		link.click();
		setTimeout(() => URL.revokeObjectURL(url), 0);
	}

	function submit(event: SubmitEvent) {
		event.preventDefault();
		if (!confirmsRecoveryKey(recoveryKey, typed)) {
			error = `That isn’t how the key ends. Type its last ${CONFIRM_CHARS} characters, as shown above.`;
			return;
		}
		confirmed = true;
		onconfirmed();
	}

	onMount(() => {
		const warn = (event: BeforeUnloadEvent) => {
			if (!confirmed) event.preventDefault();
		};
		addEventListener('beforeunload', warn);
		return () => removeEventListener('beforeunload', warn);
	});
</script>

<div class="grid gap-6">
	<p class="max-w-prose font-sans text-sm text-fg-muted">
		If you forget your password, this key is the only way back into your topics: whsp can’t reset it for you. It is
		shown once. Keep it in a password manager or on paper, away from this device.
	</p>

	<Panel label="Recovery key" meta={email}>
		<p class="text-base break-all text-phosphor select-all sm:text-lg" data-testid="recovery-key">
			<code>{recoveryKey}</code>
		</p>
		<div class="mt-4 flex flex-wrap items-center gap-3">
			<CopyButton value={recoveryKey} label="Copy recovery key" text />
			<Button variant="outline" size="sm" onclick={download}>
				<Download strokeWidth={1.5} aria-hidden="true" />
				Download as a text file
			</Button>
		</div>
	</Panel>

	<form class="grid max-w-md gap-2" onsubmit={submit} novalidate>
		<Label for="confirm-key">Type the last {CONFIRM_CHARS} characters of the key</Label>
		<div class="flex gap-2">
			<Input
				id="confirm-key"
				bind:value={typed}
				autocomplete="off"
				spellcheck={false}
				autocapitalize="off"
				maxlength={CONFIRM_CHARS + 4}
				aria-invalid={error !== null}
				class="flex-1"
			/>
			<Button type="submit" class="shrink-0">I’ve saved it: continue</Button>
		</div>
		<FormAlert message={error} />
	</form>
</div>
