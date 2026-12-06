<script lang="ts">
	import FilterSelect from '$lib/components/app/FilterSelect.svelte';
	import { chooseLocale, localeName } from '$lib/i18n';
	import { m } from '$lib/paraglide/messages';
	import { getLocale, locales, toLocale } from '$lib/paraglide/runtime';

	let { id = 'language-switcher' }: { id?: string } = $props();

	let selected = $state(getLocale());
	const options = locales.map((locale) => ({
		value: locale,
		label: localeName(locale),
		lang: locale,
		translate: 'no' as const
	}));

	function onChange(nextValue: string) {
		const next = toLocale(nextValue);
		if (next === undefined) return;
		selected = next;
		void chooseLocale(next);
	}
</script>

<FilterSelect {id} label={m.app_language_label()} bind:value={selected} {options} onchange={onChange} />
