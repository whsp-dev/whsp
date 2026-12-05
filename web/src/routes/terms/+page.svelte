<script lang="ts">
	import LegalPage from '$lib/components/site/LegalPage.svelte';
	import Terms from '$lib/content/en-GB/Terms.svelte';
	import { localized } from '$lib/i18n';
	import { m } from '$lib/paraglide/messages';

	// The Terms of Service, in the page's language: each translation is a whole document, checked as one (see lib/content).
	const Body = localized({ 'en-GB': Terms });
</script>

<LegalPage title={m.legal_terms_title()} description={m.legal_terms_description()}><Body /></LegalPage>
