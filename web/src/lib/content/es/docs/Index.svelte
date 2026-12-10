<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<p>
	whsp envía notificaciones desde las máquinas que hacen el trabajo a los dispositivos que llevas contigo, selladas para
	que el servidor que hay en medio no pueda leerlas. ¿Primera vez por aquí? El <!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section. -->
	<a class="link-quiet" href={quickStart}>inicio rápido</a> lleva dos minutos: una cuenta, la CLI, un primer mensaje.
</p>

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}><strong>Usar la CLI</strong></a>: instálala, inicia sesión en una
		máquina, crea temas, envía desde scripts, cron y CI, y lee en un terminal.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>Tener tu propio servidor</strong></a>: el mismo
		servidor que ejecuta whsp.dev, en una máquina Linux tuya, con tus propios límites.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}>
			<strong>Cómo tus mensajes siguen siendo privados</strong>
		</a>: qué se sella y dónde, qué ve el servidor y qué no ve nunca, en palabras sencillas.
	</li>
</ul>
