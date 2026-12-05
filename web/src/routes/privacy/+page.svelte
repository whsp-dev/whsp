<script lang="ts">
	import LegalPage from '$lib/components/site/LegalPage.svelte';
	import Privacy from '$lib/content/en-GB/Privacy.svelte';
	import { localized } from '$lib/i18n';
	import { m } from '$lib/paraglide/messages';

	// The Privacy Policy, in the page's language: each translation is a whole document, checked as one (see lib/content).
	const Body = localized({ 'en-GB': Privacy });
</script>

<LegalPage title={m.legal_privacy_title()} description={m.legal_privacy_description()}><Body /></LegalPage>
