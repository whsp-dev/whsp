<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<p>
	whsp invia notifiche dalle macchine che fanno il lavoro ai dispositivi che porti con te, sigillate in modo che il
	server in mezzo non possa leggerle. Sei nuovo? La <!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section. -->
	<a class="link-quiet" href={quickStart}>guida rapida</a> richiede due minuti: un account, la CLI, un primo messaggio.
</p>

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}><strong>Usare la CLI</strong></a>: installala, fai accedere una
		macchina, crea topic, invia da script, cron e CI, e leggi in un terminale.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>Gestire un server tuo</strong></a>: lo stesso
		server che gira su whsp.dev, su una tua macchina Linux, con i tuoi limiti.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}><strong>Come i tuoi messaggi restano privati</strong></a>:
		cosa viene sigillato e dove, cosa vede il server e cosa non vede mai, in parole semplici.
	</li>
</ul>
