<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<p>
	whsp envoie des notifications depuis les machines qui font le travail vers les appareils que vous avez sur vous,
	scellées pour que le serveur entre les deux ne puisse pas les lire. Vous découvrez whsp&nbsp;? Le <!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section. -->
	<a class="link-quiet" href={quickStart}>démarrage rapide</a> prend deux minutes&nbsp;: un compte, la CLI, un premier message.
</p>

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}><strong>Utiliser la CLI</strong></a>&nbsp;: installez-la,
		connectez une machine, créez des sujets, envoyez depuis vos scripts, cron et la CI, et lisez dans un terminal.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>Héberger votre serveur</strong></a>&nbsp;: le
		même serveur que celui de whsp.dev, sur une machine Linux à vous, avec vos propres limites.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}>
			<strong>Comment vos messages restent privés</strong>
		</a>&nbsp;: ce qui est scellé et où, ce que le serveur voit et ce qu’il ne voit jamais, en termes simples.
	</li>
</ul>
