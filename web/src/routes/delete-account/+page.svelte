<script lang="ts">
	import LegalPage from '$lib/components/site/LegalPage.svelte';
	import DeleteAccount from '$lib/content/en-GB/DeleteAccount.svelte';
	import { localized } from '$lib/i18n';
	import { m } from '$lib/paraglide/messages';

	// Deleting an account, in the page's language: each translation is a whole document, checked as one (see lib/content).
	// Google Play links this page as the app's delete account URL.
	const Body = localized({ 'en-GB': DeleteAccount });
</script>

<LegalPage title={m.legal_delete_title()} description={m.legal_delete_description()}><Body /></LegalPage>
