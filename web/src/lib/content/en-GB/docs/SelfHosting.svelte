<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import CodeBlock from '$lib/components/site/CodeBlock.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// Running a server of your own. Every fact here comes from README.md (Self-hosting on Linux), deploy/ and docs/PROTOCOL.md
	// (§6, Running whsp-server): change this page with them.
	const install =
		"deploy/push.sh you@host arm64\nssh -t you@host 'sudoedit /etc/whsp.env && sudo systemctl start whsp'";
	const backup = `sqlite3 /var/lib/whsp/whsp.db "VACUUM INTO '/backup/whsp.db'"`;
</script>

<p>
	Most people don’t need to: whsp.dev is free, and it can’t read a sealed topic’s messages any more than a server of
	yours could (<a class="link-quiet" href={siteHref('/docs/security')}>how your messages stay private</a>). If you like
	running your own, it’s the same server whsp.dev runs, with your own limits, for personal and other noncommercial use.
</p>

<h2 id="need">What you need</h2>
<ul>
	<li>
		A Linux machine with glibc and SQLite 3.40 or newer, x64 or arm64: Debian 13 and Raspberry Pi OS are what it’s tried
		on
	</li>
	<li>A domain with HTTPS in front of the server: a reverse proxy or a tunnel on the same machine</li>
	<li>A Mac to build it on, for now: there’s no ready-made server to download yet</li>
</ul>

<h2 id="install">Install</h2>
<p>
	From a copy of the <RepoLink>source</RepoLink> on your Mac, this builds the server and the web app, installs them as a systemd
	service and asks for <code>sudo</code> on the machine:
</p>
<div class="mt-3">
	<CodeBlock code={install} label="Copy the install commands" />
</div>
<p>
	The first install doesn’t start it: fill in <code>/etc/whsp.env</code> first, made from
	<RepoLink path="deploy/whsp.env.example">the example</RepoLink>. It runs as its own user, keeps its database in
	<code>/var/lib/whsp</code> and listens on <code>127.0.0.1</code> for your proxy. Running <code>push.sh</code> again updates
	it and keeps your settings and data.
</p>

<h2 id="settings">Settings</h2>
<TableScroll label="The main settings">
	<table>
		<thead>
			<tr><th scope="col">Setting</th><th scope="col">What it does</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td><code>false</code> once your own account exists, so nobody else signs up</td>
			</tr>
			<tr><td><code>WHSP_MAX_TOPICS</code></td><td>The most topics an account has: <code>100</code> unless set</td></tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>The most messages an account’s topics take a day: no limit unless set</td>
			</tr>
			<tr><td><code>WHSP_MAX_TTL</code></td><td>The longest a message is kept: <code>7d</code> unless set</td></tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>Your proxy’s address (<code>127.0.0.1</code>), so each client gets its own rate limits</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>Every setting is in <RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">the protocol</RepoLink>.</p>

<h2 id="use">Use it</h2>
<p>
	Sign up in its web app, at your domain’s <code>/app</code>, then point the CLI at it:
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="Copy the sign-in command" />
</div>
<p>
	The phone apps use whsp.dev for now: choosing your own server in them is coming. Browsers get notifications from your
	server as they do from whsp.dev.
</p>

<h2 id="backups">Back up</h2>
<p>
	Keep <code>/etc/whsp.env</code> and a copy of the database taken while it runs, never the live file. As the
	<code>whsp</code> user:
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="Copy the backup command" />
</div>
