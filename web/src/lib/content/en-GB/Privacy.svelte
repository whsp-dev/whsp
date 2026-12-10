<script lang="ts">
	import { resolve } from '$app/paths';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { legal } from '$lib/site/legal';
	import { FREE, PRO } from '$lib/site/plans';

	// What whsp.dev holds, sees and passes on, and for how long. Every fact here comes from the code and docs/ARCHITECTURE.md
	// (Security model), docs/PROTOCOL.md (Server Storage, Running whsp-server) and deploy/backup: change this page with them. The
	// plans' limits come from FREE and PRO, as the terms' and the landing's do.
	const mail = `mailto:${legal.contact}`;
</script>

<p>
	This policy covers the hosted whsp service: the website at whsp.dev, the web app at whsp.dev/app, the whsp apps for
	Android, iPhone and iPad, and the relay behind them. The controller of your personal data is {legal.operator}.
	Contact:
	<a class="link-quiet" href={mail}>{legal.contact}</a>.
</p>
<p>
	whsp’s source is published, so you don’t have to take this page’s word for it: <RepoLink>the code</RepoLink> shows what
	is sent and stored. If you run your own whsp server, its operator is responsible for it and this policy doesn’t apply to
	it. A self-hosted server sends us nothing.
</p>

<h2>The short version</h2>
<ul>
	<li>
		<strong>Messages are encrypted on the machine that sends them</strong> and opened only on your devices, unless you
		make a webhook topic: its messages reach us as they are sent, and we seal them as they arrive (see Webhook topics).
		Either way the relay stores ciphertext it can’t read, and deletes it when it expires ({FREE.keptHours} hours at most on
		Free, {PRO.keptHours / 24} days on Pro).
	</li>
	<li>
		<strong>Your password never leaves your device.</strong> Topic names and keys live in an encrypted vault that only you
		can open. We can’t read it, and we can’t reset your password.
	</li>
	<li>
		<strong>What we do hold:</strong> your email address, the metadata in the table below (which topics are yours, when messages
		arrive, their size and priority) and encrypted backups.
	</li>
	<li>
		No analytics, advertising, tracking or cookies, and no fonts or scripts from other sites, except the human check at
		sign-up.
	</li>
</ul>

<h2>What we can’t see</h2>
<p>
	By design, and not only by promise: the relay never receives what your sealed topics’ messages say, your topic names
	or icons, your topics’ secret keys, your password, or the keys that unlock your vault and recovery key. Nobody can
	make us hand over what we don’t have, and nobody who breaks into the server finds it there.
</p>

<h2>Webhook topics</h2>
<p>When you make a topic, you choose how it receives messages. For a <strong>webhook</strong> topic:</p>
<ul>
	<li>
		Each message (its <strong>title, text, tags, links and priority</strong>) reaches us over HTTPS, as with any web
		service.
	</li>
	<li>
		We seal it with the topic’s public key <strong>as soon as it arrives</strong> and store only the sealed copy. The original
		isn’t saved, logged, analysed or shared.
	</li>
	<li>
		We keep the topic’s <strong>public key</strong> (to seal with) and a <strong>fingerprint of its URL</strong> (to recognise
		it). Neither can open a message.
	</li>
	<li>
		Because we do the sealing, these messages aren’t end-to-end encrypted the way a sealed topic’s are. Once stored,
		they’re as unreadable to us as any other.
	</li>
</ul>
<p>Sealed topics stay end-to-end encrypted (What we can’t see, above).</p>
<!-- A table wider than a phone scrolls sideways, so the keyboard has to reach it. -->
<!-- svelte-ignore a11y_no_noninteractive_tabindex -->
<div class="table-scroll" role="region" aria-label="Sealed and webhook topics compared" tabindex="0">
	<table>
		<thead>
			<tr><td></td><th scope="col">Sealed</th><th scope="col">Webhook</th></tr>
		</thead>
		<tbody>
			<tr><th scope="row">Who seals it</th><td>The sender</td><td>whsp.dev, on arrival</td></tr>
			<tr><th scope="row">End-to-end</th><td>Yes</td><td>No</td></tr>
			<tr><th scope="row">Stored as</th><td>Sealed</td><td>Sealed</td></tr>
			<tr>
				<th scope="row">Sender needs</th>
				<td><code>whsp pub</code>, the bridge or a publish key</td>
				<td>The URL</td>
			</tr>
		</tbody>
	</table>
</div>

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
				<td>Devices that get notifications</td>
				<td>
					For each phone, and each browser you turn notifications on in: its push service’s token (for a browser, its
					subscription address), the keys its pushes are encrypted with (browsers, iPhones and iPads), a random ID for
					it, its name, which session registered it and when, and which topics it mutes, to wake it when a message
					arrives.
				</td>
				<td>Until that session ends, or 60 days after the device last registered</td>
			</tr>
			<tr>
				<td>Topics</td>
				<td>
					Each topic’s ID (a hash of its public key, not its name), which account holds it and when it was added, to
					route messages and to apply your plan’s topic limit ({FREE.topics} on Free, {PRO.topics} on Pro). For a webhook
					topic, also its public key, to seal its messages with, and a fingerprint of its URL, to recognise it.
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
					Until it expires ({FREE.keptHours} hours at most on Free and {PRO.keptHours / 24} days on Pro; the sender can pick
					a shorter time, down to 1 hour), 200 newer messages arrive on its topic, or you delete it or its topic
				</td>
			</tr>
			<tr>
				<td>Today’s message count</td>
				<td>
					How many messages your topics have taken today (UTC) and which day that is, a number and a date and nothing
					about the messages, to apply your plan’s daily limit ({FREE.messagesPerDay} messages on Free, {PRO.messagesPerDay}
					on Pro).
				</td>
				<td>Replaced on the first message of each day; until your account is deleted</td>
			</tr>
			<tr>
				<td>Removed messages</td>
				<td>
					When a message expires, is deleted or is pushed out, or its topic is removed: the message’s ID, its topic’s ID
					and when it went, never its content, so your other devices learn it’s gone the next time they catch up.
				</td>
				<td>7 days after it went</td>
			</tr>
			<tr>
				<td>CLI sign-in requests</td>
				<td>
					When you run <code>whsp login</code>: the CLI’s public key, its device name, the short code and the encrypted
					bundle your browser sends it.
				</td>
				<td>10 minutes, or until the CLI collects it</td>
			</tr>
			<tr>
				<td>Your plan and payments</td>
				<td>
					If you buy Pro: your plan and until when it’s paid, your Stripe customer and subscription ids, and for each
					payment its amount, date and the period it bought. Never your card or bank details, which only Stripe sees.
				</td>
				<td>Until your account is deleted; payment records as long as tax law requires</td>
			</tr>
			<tr>
				<td>Message counts</td>
				<td>
					How many messages your topics took each hour, so the operator can see how the service is used. The daily limit
					uses today’s message count above, not these. Never what they said.
				</td>
				<td>30 days</td>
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
	<li>
		<strong>A webhook topic’s messages</strong>, in memory, for the moment it takes to seal them (see Webhook topics).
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
		<strong>Local storage</strong> keeps your email address (to name the account on the lock screen), your light or dark theme,
		and your chosen language if you pick one. None of them is sent to us, and signing out forgets the email address. If you
		turn notifications on in a browser, its IndexedDB also keeps your chosen language (and, if you enable message content,
		the topic names and non-exportable keys needed to open push notifications); turning notifications off or signing out deletes
		it.
	</li>
	<li>
		<strong>The Android app</strong> keeps its sign-in token and vault key encrypted under a key in the phone’s Keystore,
		and your messages as the relay sends them, still encrypted. It sends no analytics or crash reports.
	</li>
	<li>
		<strong>The iPhone and iPad app</strong> keeps its sign-in token and vault key in the Keychain, shared only with its own
		notification extension so it can open notifications, and your messages as the relay sends them, still encrypted. It sends
		no analytics or crash reports.
	</li>
	<li>
		<strong>The CLI</strong> keeps its sign-in and topic keys on your machine and talks only to the server you point it at.
		It sends no analytics or crash reports.
	</li>
</ul>

<h2>Stripe</h2>
<p>
	If you buy Pro, you pay on Stripe’s checkout. Stripe (Stripe Payments Europe, Ltd., in Ireland) sells you the
	subscription as merchant of record: it collects your card, your address and what tax law needs, charges you, and sends
	the receipts, under its own privacy policy. It tells us your plan, your customer and subscription ids, your email
	address and each payment’s amount and date, never your card. You change or cancel the subscription with Stripe, at
	link.com.
</p>

<h2>Cloudflare</h2>
<p>
	whsp.dev runs on hardware we operate ourselves, in {legal.country}, and reaches the internet through Cloudflare, which
	handles DNS and HTTPS for it. That means Cloudflare processes your IP address and every request to whsp.dev. It can
	see the parts of a request that aren’t end-to-end encrypted: your email address and the sign-in key your device
	derives when you sign up or sign in (not your password, and it can’t open your vault), the messages sent to a webhook
	topic, and the metadata above. A sealed topic’s messages, your vault and your topic keys stay encrypted end to end, so
	Cloudflare can’t read them either.
</p>
<p>
	Signing up on whsp.dev also runs Cloudflare Turnstile, a check that you are a person. It processes signals from your
	browser under Cloudflare’s own privacy policy. Nothing else on whsp.dev loads from another site.
</p>

<h2>Push services</h2>
<p>
	To show a notification while whsp is closed, the relay sends a push through the service that reaches your device. That
	service learns a token for your device, that it got something, when, and how urgent it was (which follows the
	message’s priority). It never learns what a message says.
</p>
<ul>
	<li>
		<strong>Android: Google’s Firebase Cloud Messaging.</strong> The app registers with it once you sign in, which gives Google
		an installation ID for the app, and unregisters when you sign out. Each push says only “sync”: no topic, title or message.
		The app then fetches your messages from whsp.dev and decrypts them on the phone.
	</li>
	<li>
		<strong>iPhone and iPad: Apple Push Notification service.</strong> Each push holds the newest message, still encrypted
		for its topic, inside a layer encrypted for your device alone and padded to one size, with placeholder text the device
		replaces. Apple can’t read the message.
	</li>
	<li>
		<strong>Browsers: the browser’s own push service</strong> (Google’s for Chrome, Mozilla’s for Firefox, Apple’s for Safari,
		Microsoft’s for Edge), only if you turn notifications on in that browser. The push is encrypted for that browser alone
		and padded to one size, and inside it the message is still encrypted for its topic.
	</li>
</ul>
<p>Each push service handles this under its own privacy policy.</p>

<h2>Backups</h2>
<p>
	The relay’s database is backed up every 5 minutes, encrypted, to backup storage we run ourselves. Backups hold what
	the table above lists, so messages in them are still ciphertext. We keep the newest 72 backups, then one an hour for 2
	days and one a day for 23 days, and prune them every week. <strong>
		Deleted data can stay in a backup for up to 30 days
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
		human check at sign-up, preventing abuse, backups, and counting how many messages accounts send.
	</li>
	<li>
		<strong>Legal obligations (article 6(1)(c)):</strong> where the law requires us to keep or disclose something.
	</li>
</ul>
<p>We don’t sell your data or use it for advertising, and we make no automated decisions with legal effects on you.</p>

<h2>Who receives data</h2>
<ul>
	<li><strong>Cloudflare:</strong> network delivery, DNS, HTTPS and Turnstile, as above.</li>
	<li><strong>Stripe:</strong> if you buy Pro, the payment and the subscription, as above.</li>
	<li>
		<strong>Google, Apple, Mozilla and Microsoft:</strong> the push services that wake your device or browser, as above, only
		for the devices you use.
	</li>
	<li>
		<strong>GitHub:</strong> if you use the source repository, download a release or open an issue, under GitHub’s own policy.
		Issues are public.
	</li>
</ul>
<p>
	Cloudflare, GitHub, Stripe and the push services are in the United States or process data there. Where data leaves the
	EU, it relies on safeguards such as the EU-US Data Privacy Framework or the European Commission’s standard contractual
	clauses.
</p>
<p>
	We disclose data to authorities only when the law requires it, and we can only disclose what this page lists: never
	what your messages say. We may also pass data to whoever takes over whsp.dev, under this policy.
</p>

<h2>Your rights</h2>
<p>
	Depending on where you live, you can ask for access to your data, a correction, deletion, a limit on how it is used or
	a copy to take elsewhere, and you can object to uses based on our legitimate interests. Write to <a
		class="link-quiet"
		href={mail}
	>
		{legal.contact}
	</a>. You can remove topics and their messages yourself in the web app. You can delete your account yourself, from
	Account in the web app (<a class="link-quiet" href={resolve('/delete-account')}>deleting your account</a> gives the
	steps and what stays in backups). Because we never email you, we’ll ask you to prove that the account is yours before
	we act on a request. In the EU you can also complain to your data protection authority; in {legal.country}
	that is ANSPDCP (dataprotection.ro).
</p>

<h2>Security</h2>
<p>
	End-to-end encryption is the main protection: on a sealed topic, what matters most never reaches us, and every message
	is stored only sealed. Beyond that we use HTTPS, store sign-in checks and tokens only as hashes, and encrypt backups.
	No system is perfectly secure, so we can’t guarantee the safety of data. If a breach affects you, we’ll say so on
	whsp.dev and in the source repository, since we have no other way to reach you.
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
