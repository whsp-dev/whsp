<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// The security model in plain words. Every fact here comes from docs/ARCHITECTURE.md (Security model) and docs/PROTOCOL.md:
	// change this page with them, and with the privacy policy, which says the same for whsp.dev.
</script>

<p>
	A message is sealed on the machine that sends it and opened only on your devices. The server in between stores and
	forwards something it can’t open, whether it’s whsp.dev or a server of your own.
</p>

<h2 id="sealed">Sealed where they’re sent</h2>
<p>
	Each topic has its own pair of keys. <code>whsp pub</code> seals a message with the topic’s public key before it leaves
	the machine; only the topic’s secret key opens it, and that key is in your vault, on your devices. The server gets an envelope:
	which topic it’s for, how urgent it is, how long to keep it, and bytes it can’t read.
</p>

<h2 id="server">What the server sees</h2>
<TableScroll label="What the server sees and never sees">
	<table>
		<thead>
			<tr><th scope="col">The server sees</th><th scope="col">It never sees</th></tr>
		</thead>
		<tbody>
			<tr><td>Which topics are yours, as ids</td><td>Your topics’ names</td></tr>
			<tr>
				<td>When each message arrives, its size, its priority and how long to keep it</td>
				<td>What a sealed topic’s messages say</td>
			</tr>
			<tr>
				<td>Your email, and when each of your devices was added and last active</td>
				<td>Your password, your recovery key or your devices’ names</td>
			</tr>
			<tr><td>The addresses your devices connect from</td><td>Any key that opens a message or your vault</td></tr>
		</tbody>
	</table>
</TableScroll>
<p>
	That’s by design: the priority stays outside so urgent messages go first, and how long to keep a message so the server
	knows when to delete it. If what a topic’s timing would say matters to you, split it into two topics.
</p>

<h2 id="password">Your password and keys</h2>
<p>
	Your password never leaves your device. It’s turned into keys there: one proves it’s you, the other unlocks your
	<strong>vault</strong>, where your topics’ names and keys are kept, encrypted. The server stores the vault and can’t
	open it, which is how a new device gets every topic when you sign in.
</p>
<p>
	The <strong>recovery key</strong> you’re shown at sign-up opens the same vault. Keep it: if you forget your password, it
	gets you back in with nothing lost. Without either, nobody can open your vault, us included.
</p>
<p>
	Signing the CLI in doesn’t type your password in a terminal either: <code>whsp login</code> shows a link, and the web app
	where you’re signed in seals the session to that one machine once you approve it.
</p>

<h2 id="machines">Keys for machines</h2>
<p>
	A server or a cron job doesn’t need your account. Give it a topic’s <strong>publish key</strong>
	(<code>whsp_pub_…</code>): it can send to that topic and nothing else. If it leaks, someone can send to that topic,
	but can’t read it or anything else; delete the topic, make a new one and give the machine its key.
</p>

<h2 id="webhooks">Webhook topics</h2>
<p>
	Some apps can only call a URL. For them you can make a topic a <strong>webhook topic</strong>, a choice you make when
	you add it and keep for its life. Its messages reach the server as they were sent, and the server seals each one the
	moment it arrives and keeps only the sealed copy. So the server does see what those messages say, on their way in, and
	never a sealed topic’s. Whoever has the URL can send to the topic: a new URL stops the old one at once. To keep such
	an app sealed end to end, run <code>whsp bridge</code> next to it (<a class="link-quiet" href={siteHref('/docs/cli')}>
		Use the CLI
	</a>).
</p>

<h2 id="notifications">Notifications</h2>
<p>
	To reach a phone or a browser while its app is closed, the server asks Apple, Google or the browser’s maker to wake
	it. They learn that something arrived and when, never what: the message inside stays sealed until your device opens
	it. Notifications in a browser are off until you turn them on.
</p>

<h2 id="check">Check it yourself</h2>
<p>
	whsp’s source is published. The <RepoLink path="docs/ARCHITECTURE.md#security-model">security model</RepoLink> has every
	detail of what’s above, and the <RepoLink path="docs/PROTOCOL.md">protocol</RepoLink> the encryption, with test vectors
	every client passes.
</p>
