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
	Envía desde scripts, cron y CI, y lee en un terminal. La CLI funciona en macOS (Apple silicon) y Linux (x64 y arm64);
	en Windows, usa la aplicación web o ejecuta la CLI de Linux en WSL.
</p>

<h2 id="install">Instalación</h2>
<h3>macOS, o Linux con Homebrew</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Copiar el comando de Homebrew" /></div>
<h3>Debian y Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="Copiar los comandos de apt" /></div>
<h3>Fedora, RHEL, Rocky Linux y AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="Copiar los comandos de dnf" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="Copiar el comando de AUR" /></div>
<h3>Cualquier otro: el archivo de la versión</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Copiar los comandos del archivo para Linux" /></div>
<p>En un Mac sin Homebrew:</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="Copiar los comandos del archivo para macOS" /></div>

<h2 id="sign-in">Iniciar sesión</h2>
<p>
	<code>whsp login</code> muestra un enlace e intenta abrirlo. Ábrelo donde tengas la sesión iniciada en la aplicación
	web, comprueba que el código coincide y apruébalo: no se escribe ninguna contraseña en el terminal.
	<code>whsp whoami</code> indica en qué cuenta y en qué servidor tiene la sesión iniciada esta máquina, y
	<code>whsp logout</code> la cierra.
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="Copiar el comando de inicio de sesión" /></div>

<h2 id="topics">Temas</h2>
<p>
	Un tema es adonde van los mensajes: uno para las copias de seguridad, otro para la puerta de entrada. Los temas viven
	en tu bóveda, así que los tiene cada dispositivo en el que inicias sesión.
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="Copiar los comandos de temas" />
</div>
<p>
	Silenciar un tema lo deja fuera de <code>whsp sub</code> sin tema, de «Todos sin silenciar» en la bandeja de entrada y de
	las notificaciones, en todos tus dispositivos; sus mensajes siguen llegando. Eliminar un tema borra sus mensajes del servidor
	y hace que sus claves dejen de funcionar.
</p>

<h2 id="send">Enviar</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="Copiar los comandos de envío" />
</div>
<p>Sin mensaje, <code>pub</code> lo lee de su entrada.</p>
<TableScroll label="Opciones de whsp pub">
	<table>
		<thead>
			<tr><th scope="col">Opción</th><th scope="col">Qué hace</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>Un título encima del texto</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					De <code>1</code> a <code>5</code>, o <code>min</code>, <code>low</code>, <code>default</code>,
					<code>high</code>, <code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>Etiquetas: repite la opción o sepáralas con comas</td></tr>
			<tr><td><code>--click</code></td><td>Un enlace que abre la notificación</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>Un botón que abre un enlace, hasta tres</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					Cuánto tiempo lo conserva el servidor: de <code>1h</code> a <code>7d</code>, <code>3d</code> si no indicas
					nada. Un servidor no conserva nada más tiempo del que permite, y <code>pub</code> te dice cuándo caduca.
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">Desde un servidor, cron o CI</h2>
<p>
	Una máquina que solo envía no necesita tu cuenta: dale la <strong>clave de publicación</strong> del tema, que puede enviar
	a ese tema pero no leerlo. En tu máquina:
</p>
<div class="mt-3">
	<CodeBlock code="whsp topics key backups > backups.env" label="Copiar el comando de la clave de publicación" />
</div>
<p>
	Luego usa el archivo donde se ejecuta el trabajo: un <code>EnvironmentFile</code> de systemd, un
	<code>--env-file</code> de Docker, un secreto de CI o, en un shell:
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="Copiar los comandos para el servidor" />
</div>
<p>
	Una máquina que solo lee un tema, como una pantalla que muestra alertas, recibe en su lugar la clave secreta:
	<code>whsp topics key backups --secret</code>. Guarda las claves en un archivo o en una variable y no en la línea de
	comandos, donde quedarían en el historial de tu shell.
</p>

<h2 id="read">Leer</h2>
<p>
	<code>whsp sub</code> muestra lo que hay guardado y luego espera mensajes nuevos. Con un tema, solo ese; sin ninguno, todos
	los temas que no hayas silenciado, y cada línea dice de cuál es.
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="Copiar el comando de lectura" /></div>
<TableScroll label="Opciones de whsp sub">
	<table>
		<thead>
			<tr><th scope="col">Opción</th><th scope="col">Qué hace</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>Mostrar lo guardado y terminar</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>Terminar después de ese número de mensajes</td></tr>
			<tr><td><code>--json</code></td><td>Un objeto JSON por línea, para scripts</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>Borrar cada mensaje del servidor una vez mostrado, para un tema que solo lee esta máquina</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	El servidor conserva cada mensaje hasta que caduca, se haya entregado o no, así que un dispositivo que estuvo
	desconectado se pone al día cuando vuelve.
</p>

<h2 id="webhooks">Aplicaciones que solo pueden llamar a una URL</h2>
<p>
	Home Assistant, Uptime Kuma, un router: cualquier cosa con un ajuste de ntfy o un webhook puede publicar en un <strong>
		tema webhook
	</strong>. El servidor sella cada uno de sus mensajes en cuanto llega (<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		cómo tus mensajes siguen siendo privados
	</a>).
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="Copiar los comandos del tema webhook" />
</div>
<p>
	Para que el tema siga sellado de extremo a extremo, ejecuta <code>whsp bridge</code> junto a la aplicación: acepta el
	formato de ntfy y sella cada mensaje en esa máquina con una clave de publicación. Su <RepoLink path="docs/BRIDGE.md">
		guía
	</RepoLink> tiene los detalles y una imagen de Docker.
</p>

<h2 id="more">Servidores, registros y actualizaciones</h2>
<ul>
	<li>
		<strong>Otro servidor:</strong> <code>whsp login --server https://whsp.example.com</code>, o
		<code>WHSP_SERVER</code>; whsp.dev si no indicas nada.
	</li>
	<li>
		<strong>Por qué falló un comando:</strong> <code>WHSP_LOG=debug</code> muestra lo que hizo, sin claves ni tokens.
	</li>
	<li>
		<strong>Códigos de salida:</strong> <code>0</code> hecho, <code>1</code> rechazado o no se pudo contactar con el
		servidor, <code>2</code> un error en el comando.
	</li>
	<li>
		<strong>Actualizar:</strong> igual que la instalaste (<code>brew upgrade whsp</code>, apt, dnf, tu ayudante de AUR).
		Cuando un servidor necesita un whsp más reciente, la CLI te lo dice y te da el comando.
	</li>
</ul>
