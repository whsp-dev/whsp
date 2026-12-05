<script lang="ts">
	import { resolve } from '$app/paths';
	import LegalPage from '$lib/components/site/LegalPage.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { legal } from '$lib/site/legal';

	// What whsp.dev holds, sees and passes on, and for how long. Every fact here comes from the code and docs/ARCHITECTURE.md
	// (Security model), docs/PROTOCOL.md (Server Storage, Running whsp-server) and deploy/backup: change this page with them.
	const mail = `mailto:${legal.contact}`;
</script>

<LegalPage
	title="Privacy Policy"
	description="What whsp.dev can and can’t see, what it keeps and for how long, and who else is involved."
>
	<p>
		This policy covers the hosted whsp service: the website at whsp.dev, the web app at whsp.dev/app and the relay
		behind them. The controller of your personal data is {legal.operator}. Contact:
		<a class="link-quiet" href={mail}>{legal.contact}</a>.
	</p>
	<p>
		whsp is open source, so you don’t have to take this page’s word for it: <RepoLink>the code</RepoLink> shows what is sent
		and stored. If you run your own whsp server, its operator is responsible for it and this policy doesn’t apply to it. A
		self-hosted server sends us nothing.
	</p>

	<h2>The short version</h2>
	<ul>
		<li>
			<strong>Messages are encrypted on the machine that sends them</strong> and opened only on your devices. The relay stores
			ciphertext it can’t read, and deletes it when it expires (7 days at most).
		</li>
		<li>
			<strong>Your password never leaves your device.</strong> Topic names and keys live in an encrypted vault that only you
			can open. We can’t read it, and we can’t reset your password.
		</li>
		<li>
			<strong>What we do hold:</strong> your email address, the metadata in the table below (which topics are yours, when
			messages arrive, their size and priority) and encrypted backups.
		</li>
		<li>
			No analytics, advertising, tracking or cookies, and no fonts or scripts from other sites, except the human check
			at sign-up.
		</li>
	</ul>

	<h2>What we can’t see</h2>
	<p>
		By design, and not only by promise: the relay never receives what your messages say, your topic names or icons, your
		topics’ secret keys, your password, or the keys that unlock your vault and recovery key. Nobody can make us hand
		over what we don’t have, and nobody who breaks into the server finds it there.
	</p>

	<h2>What the relay stores</h2>
	<!-- A table wider than a phone scrolls sideways, so the keyboard has to reach it. -->
	<!-- svelte-ignore a11y_no_noninteractive_tabindex -->
	<div class="table-scroll" role="region" aria-label="What the relay stores" tabindex="0">
		<table>
			<thead>
				<tr><th>What</th><th>Why</th><th>How long</th></tr>
			</thead>
			<tbody>
				<tr>
					<td>Your email address</td>
					<td>
						To identify your account when you sign in or recover it. We don’t check that it’s yours and we don’t send
						email to it.
					</td>
					<td>Until your account is deleted</td>
				</tr>
				<tr>
					<td>Sign-in and recovery checks</td>
					<td>
						Salted hashes of keys your device derives from your password and from your recovery key, to check them. Not
						the password or the recovery key themselves.
					</td>
					<td>Until your account is deleted; replaced when you use your recovery key</td>
				</tr>
				<tr>
					<td>Your encrypted vault</td>
					<td>
						Your topics, encrypted on your device, and two locked copies of its key (one for your password, one for your
						recovery key), so every device you sign in on has your topics.
					</td>
					<td>Until your account is deleted</td>
				</tr>
				<tr>
					<td>Sessions</td>
					<td>
						A hash of each sign-in token, the device name it was given (such as a browser’s name, or the name your CLI
						sends), when it was made and when it was last used, to keep you signed in.
					</td>
					<td>Until you sign out, use your recovery key or your account is deleted</td>
				</tr>
				<tr>
					<td>Topics</td>
					<td>
						Each topic’s ID (a hash of its public key, not its name), which account holds it and when it was added, to
						route messages and to apply the 100-topic limit.
					</td>
					<td>Until you remove the topic</td>
				</tr>
				<tr>
					<td>Messages</td>
					<td>
						The ciphertext, its size, its priority, when it arrived and when it expires, to deliver it to your devices.
						The sender sets priority and lifetime outside the encryption so the relay can act on them.
					</td>
					<td>
						Until it expires (the sender picks 1 hour to 7 days, 3 days if not), 200 newer messages arrive on its topic,
						or you delete it or its topic
					</td>
				</tr>
				<tr>
					<td>Removed messages</td>
					<td>
						When a message expires, is deleted or is pushed out, or its topic is removed: the message’s ID, its topic’s
						ID and when it went, never its content, so your other devices learn it’s gone the next time they catch up.
					</td>
					<td>7 days after it went</td>
				</tr>
				<tr>
					<td>CLI sign-in requests</td>
					<td>
						When you run <code>whsp login</code>: the CLI’s public key, its device name, the short code and the
						encrypted bundle your browser sends it.
					</td>
					<td>10 minutes, or until the CLI collects it</td>
				</tr>
			</tbody>
		</table>
	</div>

	<h3>What the relay sees but doesn’t store</h3>
	<ul>
		<li>
			<strong>Your IP address.</strong> It is used, in memory only, to rate-limit sign-in, recovery, CLI sign-in and publishing,
			and is forgotten when the server restarts. It isn’t written to the database or the logs.
		</li>
		<li>
			<strong>When your devices connect</strong> and which of your topics they follow, while they are connected.
		</li>
	</ul>

	<h3>Logs</h3>
	<p>
		The server logs IDs it made itself (such as a request ID) and the kind of any error. By rule they never contain
		tokens, keys, email addresses, message bodies, query strings or IP addresses. Logs are deleted as they are rotated
		out.
	</p>

	<h2>In your browser and on your machines</h2>
	<ul>
		<li>
			<strong>No cookies.</strong> The web app keeps your session and vault key in the tab’s memory only, never on disk, so
			a reload asks for your password again.
		</li>
		<li>
			<strong>Local storage</strong> keeps your email address (to name the account on the lock screen) and your light or dark
			theme. Neither is sent to us, and signing out forgets the email address.
		</li>
		<li>
			<strong>The CLI</strong> keeps its sign-in and topic keys on your machine and talks only to the server you point it
			at. It sends no analytics or crash reports.
		</li>
	</ul>

	<h2>Cloudflare</h2>
	<p>
		whsp.dev runs on hardware we operate ourselves, in {legal.country}, and reaches the internet through Cloudflare,
		which handles DNS and HTTPS for it. That means Cloudflare processes your IP address and every request to whsp.dev.
		It can see the parts of a request that aren’t end-to-end encrypted: your email address and the sign-in key your
		device derives when you sign up or sign in (not your password, and it can’t open your vault), and the metadata
		above. Message contents, your vault and your topic keys stay encrypted end to end, so Cloudflare can’t read them
		either.
	</p>
	<p>
		Signing up on whsp.dev also runs Cloudflare Turnstile, a check that you are a person. It processes signals from your
		browser under Cloudflare’s own privacy policy. Nothing else on whsp.dev loads from another site.
	</p>

	<h2>Backups</h2>
	<p>
		The relay’s database is backed up every 5 minutes, encrypted, to backup storage we run ourselves. Backups hold what
		the table above lists, so messages in them are still ciphertext. We keep the newest 72 backups and then one an hour
		for 2 days, one a day for 30 days, one a week for 8 weeks and one a month for 12 months. <strong>
			Deleted data can stay in a backup for up to about 12 months
		</strong>, until that backup is pruned. We use backups only to restore the service after a failure.
	</p>

	<h2>Why we use your data</h2>
	<ul>
		<li>
			<strong>To perform our contract with you (GDPR article 6(1)(b)):</strong> running your account, storing your vault and
			delivering your messages.
		</li>
		<li>
			<strong>Our legitimate interests (article 6(1)(f)):</strong> keeping the service secure and running, rate limits, the
			human check at sign-up, preventing abuse, and backups.
		</li>
		<li>
			<strong>Legal obligations (article 6(1)(c)):</strong> where the law requires us to keep or disclose something.
		</li>
	</ul>
	<p>
		We don’t sell your data or use it for advertising, and we make no automated decisions with legal effects on you.
	</p>

	<h2>Who receives data</h2>
	<ul>
		<li><strong>Cloudflare:</strong> network delivery, DNS, HTTPS and Turnstile, as above.</li>
		<li>
			<strong>GitHub:</strong> if you use the source repository, download a release or open an issue, under GitHub’s own policy.
			Issues are public.
		</li>
	</ul>
	<p>
		Cloudflare and GitHub are in the United States or process data there. Where data leaves the EU, it relies on
		safeguards such as the EU-US Data Privacy Framework or the European Commission’s standard contractual clauses.
	</p>
	<p>
		The phone apps, when they come, will wake your phone through Apple’s and Google’s push services, sending only
		ciphertext. We’ll update this policy before they launch.
	</p>
	<p>
		We disclose data to authorities only when the law requires it, and we can only disclose what this page lists: never
		what your messages say. We may also pass data to whoever takes over whsp.dev, under this policy.
	</p>

	<h2>Your rights</h2>
	<p>
		Depending on where you live, you can ask for access to your data, a correction, deletion, a limit on how it is used
		or a copy to take elsewhere, and you can object to uses based on our legitimate interests. Write to <a
			class="link-quiet"
			href={mail}
		>
			{legal.contact}
		</a>. You can remove topics and their messages yourself in the web app. There is no delete-account button yet: until
		there is, write to us and we’ll delete your account (<a class="link-quiet" href={resolve('/delete-account')}>
			deleting your account
		</a>
		gives the steps). Because we never email you, we’ll ask you to prove that the account is yours before we act on a request.
		In the EU you can also complain to your data protection authority; in {legal.country}
		that is
		{legal.authority}.
	</p>

	<h2>Security</h2>
	<p>
		End-to-end encryption is the main protection: what matters most never reaches us. Beyond that we use HTTPS, store
		sign-in checks and tokens only as hashes, and encrypt backups. No system is perfectly secure, so we can’t guarantee
		the safety of data. If a breach affects you, we’ll say so on whsp.dev and in the source repository, since we have no
		other way to reach you.
	</p>

	<h2>Children</h2>
	<p>whsp.dev isn’t meant for anyone under 16. If you believe a child gave us data, write to us and we’ll delete it.</p>

	<h2>Changes to this policy</h2>
	<p>
		<strong>We may update this policy at any time</strong> by publishing a new version on this page, with a new date at
		the top. The history of every version is in the source repository. Unless the law requires otherwise, a new version
		applies from the day it is published. Our <a class="link-quiet" href={resolve('/terms')}>Terms of Service</a> cover your
		use of whsp.dev.
	</p>
</LegalPage>
