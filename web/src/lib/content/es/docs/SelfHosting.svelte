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
	La mayoría no lo necesita: whsp.dev es gratuito y no puede leer los mensajes de un tema sellado, igual que no podría
	un servidor tuyo (<a class="link-quiet" href={siteHref('/docs/security')}>
		cómo tus mensajes siguen siendo privados
	</a>). Si te gusta tener el tuyo, es el mismo servidor que ejecuta whsp.dev, con tus propios límites, para uso
	personal y otros usos no comerciales.
</p>

<h2 id="need">Qué necesitas</h2>
<ul>
	<li>
		Una máquina Linux con glibc y SQLite 3.40 o posterior, x64 o arm64: está probado en Debian 13 y Raspberry Pi OS
	</li>
	<li>Un dominio con HTTPS delante del servidor: un proxy inverso o un túnel en la misma máquina</li>
	<li>Un Mac en el que compilarlo, por ahora: todavía no hay un servidor listo para descargar</li>
</ul>

<h2 id="install">Instalación</h2>
<p>
	Desde una copia del <RepoLink>código fuente</RepoLink> en tu Mac, esto compila el servidor y la aplicación web, los instala
	como servicio de systemd y pide <code>sudo</code> en la máquina:
</p>
<div class="mt-3">
	<CodeBlock code={install} label="Copiar los comandos de instalación" />
</div>
<p>
	La primera instalación no lo arranca: primero rellena <code>/etc/whsp.env</code>, creado a partir
	<RepoLink path="deploy/whsp.env.example">del ejemplo</RepoLink>. Se ejecuta con su propio usuario, guarda su base de
	datos en <code>/var/lib/whsp</code> y escucha en <code>127.0.0.1</code> para tu proxy. Volver a ejecutar
	<code>push.sh</code> lo actualiza y conserva tus ajustes y tus datos.
</p>

<h2 id="settings">Ajustes</h2>
<TableScroll label="Los ajustes principales">
	<table>
		<thead>
			<tr><th scope="col">Ajuste</th><th scope="col">Qué hace</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td><code>false</code> una vez exista tu propia cuenta, para que nadie más se registre</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TOPICS</code></td><td>El máximo de temas por cuenta: <code>100</code> si no se define</td>
			</tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>El máximo de mensajes al día que aceptan los temas de una cuenta: sin límite si no se define</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TTL</code></td><td>
					El tiempo máximo que se conserva un mensaje: <code>7d</code> si no se define
				</td>
			</tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>
					La dirección de tu proxy (<code>127.0.0.1</code>), para que cada cliente tenga sus propios límites de
					frecuencia
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>Todos los ajustes están en <RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">el protocolo</RepoLink>.</p>

<h2 id="use">Usarlo</h2>
<p>
	Regístrate en su aplicación web, en <code>/app</code> de tu dominio, y luego apunta la CLI hacia él:
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="Copiar el comando de inicio de sesión" />
</div>
<p>
	Las aplicaciones móviles usan whsp.dev por ahora: poder elegir tu propio servidor en ellas está en camino. Los
	navegadores reciben las notificaciones de tu servidor igual que las de whsp.dev.
</p>

<h2 id="backups">Copias de seguridad</h2>
<p>
	Guarda <code>/etc/whsp.env</code> y una copia de la base de datos hecha mientras se ejecuta, nunca el archivo en uso.
	Como el usuario <code>whsp</code>:
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="Copiar el comando de copia de seguridad" />
</div>
