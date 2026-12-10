<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// The security model in plain words. Every fact here comes from docs/ARCHITECTURE.md (Security model) and docs/PROTOCOL.md:
	// change this page with them, and with the privacy policy, which says the same for whsp.dev.
</script>

<p>
	Un mensaje se sella en la máquina que lo envía y solo se abre en tus dispositivos. El servidor que hay en medio guarda
	y reenvía algo que no puede abrir, ya sea whsp.dev o un servidor tuyo.
</p>

<h2 id="sealed">Sellados donde se envían</h2>
<p>
	Cada tema tiene su propio par de claves. <code>whsp pub</code> sella un mensaje con la clave pública del tema antes de que
	salga de la máquina; solo la clave secreta del tema lo abre, y esa clave está en tu bóveda, en tus dispositivos. El servidor
	recibe un sobre: a qué tema va, qué urgencia tiene, cuánto tiempo conservarlo y unos bytes que no puede leer.
</p>

<h2 id="server">Qué ve el servidor</h2>
<TableScroll label="Lo que el servidor ve y lo que nunca ve">
	<table>
		<thead>
			<tr><th scope="col">El servidor ve</th><th scope="col">Nunca ve</th></tr>
		</thead>
		<tbody>
			<tr><td>Qué temas son tuyos, como ID</td><td>Los nombres de tus temas</td></tr>
			<tr>
				<td>Cuándo llega cada mensaje, su tamaño, su prioridad y cuánto tiempo conservarlo</td>
				<td>Lo que dicen los mensajes de un tema sellado</td>
			</tr>
			<tr>
				<td>Tu correo, y cuándo se añadió cada uno de tus dispositivos y cuándo estuvo activo por última vez</td>
				<td>Tu contraseña, tu clave de recuperación o los nombres de tus dispositivos</td>
			</tr>
			<tr>
				<td>Las direcciones desde las que se conectan tus dispositivos</td>
				<td>Ninguna clave que abra un mensaje o tu bóveda</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Es así a propósito: la prioridad queda fuera para que los mensajes urgentes vayan primero, y el tiempo de conservación
	para que el servidor sepa cuándo borrar el mensaje. Si te importa lo que podría revelar el ritmo de un tema, divídelo
	en dos temas.
</p>

<h2 id="password">Tu contraseña y tus claves</h2>
<p>
	Tu contraseña nunca sale de tu dispositivo. Allí se convierte en claves: una demuestra que eres tú y la otra
	desbloquea tu <strong>bóveda</strong>, donde se guardan, cifrados, los nombres y las claves de tus temas. El servidor
	guarda la bóveda y no puede abrirla; así es como un dispositivo nuevo recibe todos los temas cuando inicias sesión.
</p>
<p>
	La <strong>clave de recuperación</strong> que se te muestra al registrarte abre la misma bóveda. Guárdala: si olvidas tu
	contraseña, te permite volver a entrar sin perder nada. Sin ninguna de las dos, nadie puede abrir tu bóveda, ni siquiera
	nosotros.
</p>
<p>
	Iniciar sesión en la CLI tampoco implica escribir tu contraseña en un terminal: <code>whsp login</code> muestra un enlace,
	y la aplicación web en la que tienes la sesión iniciada sella la sesión para esa única máquina en cuanto la apruebas.
</p>

<h2 id="machines">Claves para máquinas</h2>
<p>
	Un servidor o una tarea de cron no necesita tu cuenta. Dale la <strong>clave de publicación</strong> de un tema (<code>
		whsp_pub_…
	</code>): puede enviar a ese tema y a nada más. Si se filtra, alguien puede enviar a ese tema, pero no leerlo ni nada
	más; elimina el tema, crea uno nuevo y dale su clave a la máquina.
</p>

<h2 id="webhooks">Temas webhook</h2>
<p>
	Algunas aplicaciones solo pueden llamar a una URL. Para ellas puedes convertir un tema en un <strong>
		tema webhook
	</strong>, una elección que haces al añadirlo y que se mantiene durante toda su vida. Sus mensajes llegan al servidor
	tal como se enviaron, y el servidor sella cada uno en el momento en que llega y solo guarda la copia sellada. Así que
	el servidor sí ve lo que dicen esos mensajes a su llegada, y nunca los de un tema sellado. Quien tenga la URL puede
	enviar al tema: una URL nueva anula la anterior al instante. Para mantener una aplicación así sellada de extremo a
	extremo, ejecuta <code>whsp bridge</code> junto a ella (<a class="link-quiet" href={siteHref('/docs/cli')}>
		Usar la CLI
	</a>).
</p>

<h2 id="notifications">Notificaciones</h2>
<p>
	Para llegar a un teléfono o a un navegador mientras su aplicación está cerrada, el servidor pide a Apple, a Google o
	al fabricante del navegador que lo despierte. Ellos saben que algo llegó y cuándo, pero nunca qué: el mensaje sigue
	sellado hasta que tu dispositivo lo abre. Las notificaciones en un navegador están desactivadas hasta que las activas.
</p>

<h2 id="check">Compruébalo tú mismo</h2>
<p>
	El código fuente de whsp es público. El <RepoLink path="docs/ARCHITECTURE.md#security-model">
		modelo de seguridad
	</RepoLink>
	tiene todos los detalles de lo anterior, y el <RepoLink path="docs/PROTOCOL.md">protocolo</RepoLink>, el cifrado, con
	vectores de prueba que supera cada cliente.
</p>
