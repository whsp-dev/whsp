<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<p>
	O whsp envia notificações das máquinas que fazem o trabalho para os dispositivos que você leva com você, seladas para
	que o servidor no meio do caminho não consiga lê-las. Primeira vez aqui? O <!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section. -->
	<a class="link-quiet" href={quickStart}>início rápido</a> leva dois minutos: uma conta, a CLI, uma primeira mensagem.
</p>

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}><strong>Usar a CLI</strong></a>: instale, entre em uma máquina,
		crie tópicos, envie de scripts, cron e CI, e leia no terminal.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>Ter seu próprio servidor</strong></a>: o mesmo
		servidor que roda o whsp.dev, em uma máquina Linux sua, com seus próprios limites.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}><strong>Como suas mensagens continuam privadas</strong></a>:
		o que é selado e onde, o que o servidor vê e o que ele nunca vê, em palavras simples.
	</li>
</ul>
