<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<p>
	whsp schickt Benachrichtigungen von den Rechnern, die die Arbeit erledigen, auf die Geräte, die du bei dir trägst,
	versiegelt, sodass der Server dazwischen sie nicht lesen kann. Neu hier? Der <!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section. -->
	<a class="link-quiet" href={quickStart}>Schnellstart</a> dauert zwei Minuten: ein Konto, die CLI, eine erste Nachricht.
</p>

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}><strong>Die CLI nutzen</strong></a>: installiere sie, melde einen
		Rechner an, lege Topics an, sende aus Skripten, Cron und CI und lies im Terminal.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>Eigenen Server betreiben</strong></a>: derselbe
		Server, der auch whsp.dev betreibt, auf einem eigenen Linux-Rechner, mit deinen eigenen Limits.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}><strong>Wie deine Nachrichten privat bleiben</strong></a>:
		was wo versiegelt wird, was der Server sieht und was nie, in einfachen Worten.
	</li>
</ul>
