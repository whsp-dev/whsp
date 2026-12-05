<script lang="ts">
	import { resolve } from '$app/paths';
	import LegalPage from '$lib/components/site/LegalPage.svelte';
	import { legal } from '$lib/site/legal';

	// How to delete a whsp.dev account, and what goes and what stays. Google Play links it as the app's delete account URL, so the
	// steps come first. The steps follow the web app's Account page (`DELETE /v1/account`, docs/PROTOCOL.md §4); every fact and
	// figure comes from the Privacy Policy (and the docs its header names): change this page with them.
	const mail = `mailto:${legal.contact}`;
</script>

<LegalPage
	title="Delete your account"
	description="How to have your whsp account deleted, and what whsp.dev deletes and keeps."
>
	<p>
		This page is about accounts on whsp, the hosted service at whsp.dev used by the whsp web app, the whsp CLI and the
		whsp phone app. If you use a whsp server someone else runs, ask its operator instead.
	</p>

	<h2>How to delete your account</h2>
	<ol>
		<li>Sign in to the web app at <a class="link-quiet" href={resolve('/app/account')}>whsp.dev/app</a>.</li>
		<li>Open <strong>Account</strong>: your email address at the top right, or the person icon on a phone.</li>
		<li>
			Type your password and choose <strong>Delete account</strong>. Your account is deleted at once, and every browser,
			CLI and phone signed in to it is signed out.
		</li>
	</ol>
	<p>
		If you can’t sign in because you’ve lost both your password and your recovery key, write to
		<a class="link-quiet" href={mail}>{legal.contact}</a> from the email address you signed up with. Because we never email
		you, we’ll ask you to prove that the account is yours before we delete it.
	</p>
	<p>
		You don’t have to delete your account to delete what it holds: you can remove topics and their messages yourself in
		the web app at any time.
	</p>

	<h2>What we delete</h2>
	<ul>
		<li>Your account and its email address.</li>
		<li>
			Your sign-in and recovery checks, which we hold only as salted hashes (never your password or recovery key).
		</li>
		<li>Your encrypted vault, with your topics and the locked copies of its key.</li>
		<li>Your sessions, which signs out every browser and CLI.</li>
		<li>Your topics, every message stored on them, and the records of messages that were removed.</li>
		<li>Any phones registered for push notifications, and their push tokens.</li>
	</ul>

	<h2>What we keep, and for how long</h2>
	<ul>
		<li>
			<strong>Logs</strong>, until they are rotated out. They hold IDs the server made and the kind of any error, never
			email addresses, IP addresses, tokens, keys or message bodies.
		</li>
		<li>
			<strong>Encrypted backups</strong> of the relay’s database.
			<strong> Deleted data can stay in a backup for up to about 12 months </strong>, until that backup is pruned. We
			use backups only to restore the service after a failure.
		</li>
	</ul>
	<p>
		The <a class="link-quiet" href={resolve('/privacy')}>Privacy Policy</a> says what whsp.dev holds and why, and the rest
		of your rights over it.
	</p>
</LegalPage>
