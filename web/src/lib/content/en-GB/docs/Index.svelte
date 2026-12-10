<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<p>
	whsp sends notifications from the machines that do the work to the devices you carry, sealed so the server in between
	can’t read them. New here? The <!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section. -->
	<a class="link-quiet" href={quickStart}>quick start</a> takes two minutes: an account, the CLI, a first message.
</p>

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}><strong>Use the CLI</strong></a>: install it, sign a machine in,
		make topics, send from scripts, cron and CI, and read in a terminal.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>Run your own server</strong></a>: the same
		server whsp.dev runs, on a Linux machine of yours, with your own limits.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}><strong>How your messages stay private</strong></a>: what’s
		sealed and where, what the server sees and what it never does, in plain words.
	</li>
</ul>
