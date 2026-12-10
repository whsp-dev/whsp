<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import CodeBlock from '$lib/components/site/CodeBlock.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import {
		APT_INSTALL,
		AUR_BINARY,
		BREW_INSTALL,
		DNF_INSTALL,
		LINUX_ARCHIVE_INSTALL,
		MAC_ARCHIVE_INSTALL
	} from '$lib/site/project';
	import { siteHref } from '$lib/site/href';

	// The CLI, from installing it to the bridge. Every fact here comes from README.md (CLI) and docs/BRIDGE.md: change this page
	// with them. The install commands are the landing's (src/lib/site/project.ts), so both follow each release.
	const topicCommands = 'whsp topics add backups\nwhsp topics\nwhsp topics mute backups\nwhsp topics rm backups';
	const sendCommands = 'whsp pub backups "nightly done"\ndf -h / | whsp pub alerts --title Disk --priority high';
	const serverCommands = 'set -a; . ./backups.env; set +a\nwhsp pub "nightly done"';
	const webhookCommands = 'whsp topics add door --webhook\nwhsp topics url door';
</script>

<p>
	Send from scripts, cron and CI, and read in a terminal. The CLI runs on macOS (Apple silicon) and Linux (x64 and
	arm64); on Windows, use the web app or run the Linux CLI in WSL.
</p>

<h2 id="install">Install</h2>
<h3>macOS, or Linux with Homebrew</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Copy the Homebrew command" /></div>
<h3>Debian and Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="Copy the apt commands" /></div>
<h3>Fedora, RHEL, Rocky Linux and AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="Copy the dnf commands" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="Copy the AUR command" /></div>
<h3>Anything else: the release archive</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Copy the Linux archive commands" /></div>
<p>On a Mac without Homebrew:</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="Copy the macOS archive commands" /></div>

<h2 id="sign-in">Sign in</h2>
<p>
	<code>whsp login</code> prints a link and tries to open it. Open it where you’re signed in to the web app, check that
	the code matches and approve: no password is typed in the terminal. <code>whsp whoami</code> says which account and
	server this machine is signed in to, and <code>whsp logout</code> signs it out.
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="Copy the sign-in command" /></div>

<h2 id="topics">Topics</h2>
<p>
	A topic is where messages go: one for backups, one for the front door. Topics live in your vault, so every device you
	sign in to has them.
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="Copy the topic commands" />
</div>
<p>
	Muting leaves a topic out of <code>whsp sub</code> with no topic, out of the inbox’s All and out of notifications, on every
	device; its messages still arrive. Removing a topic deletes its messages from the server and stops its keys working.
</p>

<h2 id="send">Send</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="Copy the send commands" />
</div>
<p>With no message, <code>pub</code> reads it from its input.</p>
<TableScroll label="Options for whsp pub">
	<table>
		<thead>
			<tr><th scope="col">Option</th><th scope="col">What it does</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>A title above the text</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					<code>1</code> to <code>5</code>, or <code>min</code>, <code>low</code>, <code>default</code>,
					<code>high</code>, <code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>Tags: repeat it, or separate them with commas</td></tr>
			<tr><td><code>--click</code></td><td>A link the notification opens</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>A button that opens a link, up to three</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					How long the server keeps it: <code>1h</code> to <code>7d</code>, <code>3d</code> unless you say. A server
					keeps nothing longer than it allows, and <code>pub</code> says when it runs out.
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">From a server, cron or CI</h2>
<p>
	A machine that only sends doesn’t need your account: give it the topic’s <strong>publish key</strong>, which can send
	to that topic and can’t read it. On your machine:
</p>
<div class="mt-3"><CodeBlock code="whsp topics key backups > backups.env" label="Copy the publish key command" /></div>
<p>
	Then use the file where the job runs: a systemd <code>EnvironmentFile</code>, a Docker <code>--env-file</code>, a CI
	secret, or in a shell:
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="Copy the commands for the server" />
</div>
<p>
	A machine that only reads one topic, such as a screen showing alerts, gets its secret key instead:
	<code>whsp topics key backups --secret</code>. Keep keys in a file or a variable rather than on the command line,
	where they’d stay in your shell’s history.
</p>

<h2 id="read">Read</h2>
<p>
	<code>whsp sub</code> prints what’s stored, then waits for new messages. With a topic, just that one; with none, every topic
	you haven’t muted, each line saying which.
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="Copy the read command" /></div>
<TableScroll label="Options for whsp sub">
	<table>
		<thead>
			<tr><th scope="col">Option</th><th scope="col">What it does</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>Print what’s stored, then stop</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>Stop after that many messages</td></tr>
			<tr><td><code>--json</code></td><td>One JSON object per line, for scripts</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>Delete each message from the server once shown, for a topic only this machine reads</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	The server keeps each message until its time runs out, delivered or not, so a device that was offline catches up when
	it comes back.
</p>

<h2 id="webhooks">Apps that can only call a URL</h2>
<p>
	Home Assistant, Uptime Kuma, a router: anything with an ntfy setting or a webhook can post to a <strong>
		webhook topic
	</strong>. The server seals each of its messages as it arrives (<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		how your messages stay private
	</a>).
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="Copy the webhook topic commands" />
</div>
<p>
	To keep the topic sealed end to end instead, run <code>whsp bridge</code> next to the app: it takes ntfy’s format and
	seals each message on that machine with a publish key. Its <RepoLink path="docs/BRIDGE.md">guide</RepoLink> has the details
	and a Docker image.
</p>

<h2 id="more">Servers, logs and updates</h2>
<ul>
	<li>
		<strong>Another server:</strong> <code>whsp login --server https://whsp.example.com</code>, or
		<code>WHSP_SERVER</code>; whsp.dev unless you say.
	</li>
	<li>
		<strong>Why a command failed:</strong> <code>WHSP_LOG=debug</code> prints what it did, with no keys or tokens.
	</li>
	<li>
		<strong>Exit codes:</strong> <code>0</code> done, <code>1</code> refused or the server couldn’t be reached,
		<code>2</code> a mistake in the command.
	</li>
	<li>
		<strong>Updating:</strong> the way you installed it (<code>brew upgrade whsp</code>, apt, dnf, your AUR helper).
		When a server needs a newer whsp, the CLI says so and gives the command.
	</li>
</ul>
