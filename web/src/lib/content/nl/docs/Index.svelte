<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<p>
	whsp stuurt meldingen van de machines die het werk doen naar de apparaten die je bij je hebt, verzegeld zodat de
	server daartussen ze niet kan lezen. Nieuw hier? De <!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section. -->
	<a class="link-quiet" href={quickStart}>snelstart</a> duurt twee minuten: een account, de CLI, een eerste bericht.
</p>

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}><strong>De CLI gebruiken</strong></a>: installeer hem, log een
		machine in, maak topics, verstuur vanuit scripts, cron en CI, en lees in een terminal.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>Je eigen server draaien</strong></a>: dezelfde
		server als whsp.dev, op een Linux-machine van jezelf, met je eigen limieten.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}><strong>Hoe je berichten privé blijven</strong></a>: wat er
		verzegeld wordt en waar, wat de server ziet en wat nooit, in gewone woorden.
	</li>
</ul>
