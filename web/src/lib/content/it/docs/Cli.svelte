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
	Invia da script, cron e CI, e leggi in un terminale. La CLI funziona su macOS (Apple silicon) e Linux (x64 e arm64);
	su Windows usa la web app oppure esegui la CLI per Linux in WSL.
</p>

<h2 id="install">Installazione</h2>
<h3>macOS, o Linux con Homebrew</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Copia il comando Homebrew" /></div>
<h3>Debian e Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="Copia i comandi apt" /></div>
<h3>Fedora, RHEL, Rocky Linux e AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="Copia i comandi dnf" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="Copia il comando AUR" /></div>
<h3>Tutto il resto: l’archivio della release</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Copia i comandi dell’archivio per Linux" /></div>
<p>Su un Mac senza Homebrew:</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="Copia i comandi dell’archivio per macOS" /></div>

<h2 id="sign-in">Accesso</h2>
<p>
	<code>whsp login</code> stampa un link e prova ad aprirlo. Aprilo dove hai già effettuato l’accesso alla web app,
	controlla che il codice corrisponda e approva: nel terminale non si digita nessuna password. <code>whsp whoami</code>
	indica con quale account e su quale server questa macchina ha effettuato l’accesso, e <code>whsp logout</code> la fa uscire.
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="Copia il comando di accesso" /></div>

<h2 id="topics">Topic</h2>
<p>
	Un topic è dove arrivano i messaggi: uno per i backup, uno per la porta d’ingresso. I topic stanno nella tua
	cassaforte, quindi li ritrovi su ogni dispositivo su cui accedi.
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="Copia i comandi dei topic" />
</div>
<p>
	Silenziare un topic lo esclude da <code>whsp sub</code> senza topic, da “Tutti i non silenziati” nella posta in arrivo e
	dalle notifiche, su ogni dispositivo; i suoi messaggi arrivano comunque. Rimuovere un topic ne elimina i messaggi dal server
	e ne disattiva le chiavi.
</p>

<h2 id="send">Invio</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="Copia i comandi di invio" />
</div>
<p>Senza messaggio, <code>pub</code> lo legge dal proprio input.</p>
<TableScroll label="Opzioni di whsp pub">
	<table>
		<thead>
			<tr><th scope="col">Opzione</th><th scope="col">Cosa fa</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>Un titolo sopra il testo</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					Da <code>1</code> a <code>5</code>, oppure <code>min</code>, <code>low</code>, <code>default</code>,
					<code>high</code>, <code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>Etichette: ripeti l’opzione, oppure separale con virgole</td></tr>
			<tr><td><code>--click</code></td><td>Un link che la notifica apre</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>Un pulsante che apre un link, fino a tre</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					Per quanto tempo il server lo conserva: da <code>1h</code> a <code>7d</code>, <code>3d</code> se non indichi
					altro. Un server non conserva nulla più a lungo di quanto consente, e <code>pub</code> ti dice quando scade.
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">Da un server, cron o CI</h2>
<p>
	Una macchina che si limita a inviare non ha bisogno del tuo account: dalle la <strong>chiave di pubblicazione</strong>
	del topic, che può inviare a quel topic ma non leggerlo. Sulla tua macchina:
</p>
<div class="mt-3">
	<CodeBlock code="whsp topics key backups > backups.env" label="Copia il comando della chiave di pubblicazione" />
</div>
<p>
	Poi usa il file dove gira il job: un <code>EnvironmentFile</code> di systemd, un <code>--env-file</code> di Docker, un secret
	della CI, oppure in una shell:
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="Copia i comandi per il server" />
</div>
<p>
	Una macchina che legge un solo topic, come uno schermo che mostra gli avvisi, riceve invece la sua chiave segreta:
	<code>whsp topics key backups --secret</code>. Tieni le chiavi in un file o in una variabile anziché sulla riga di
	comando, dove resterebbero nella cronologia della tua shell.
</p>

<h2 id="read">Lettura</h2>
<p>
	<code>whsp sub</code> stampa ciò che è salvato, poi attende nuovi messaggi. Con un topic, solo quello; senza, ogni topic
	che non hai silenziato, e ogni riga dice quale.
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="Copia il comando di lettura" /></div>
<TableScroll label="Opzioni di whsp sub">
	<table>
		<thead>
			<tr><th scope="col">Opzione</th><th scope="col">Cosa fa</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>Stampa ciò che è salvato, poi si ferma</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>Si ferma dopo quel numero di messaggi</td></tr>
			<tr><td><code>--json</code></td><td>Un oggetto JSON per riga, per gli script</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>Elimina ogni messaggio dal server una volta mostrato, per un topic che legge solo questa macchina</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Il server conserva ogni messaggio finché non scade, consegnato o no, così un dispositivo rimasto offline si rimette in
	pari quando torna in linea.
</p>

<h2 id="webhooks">App che possono solo chiamare un URL</h2>
<p>
	Home Assistant, Uptime Kuma, un router: tutto ciò che ha un’impostazione ntfy o un webhook può pubblicare su un <strong>
		topic webhook
	</strong>. Il server sigilla ogni suo messaggio appena arriva (<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		come i tuoi messaggi restano privati
	</a>).
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="Copia i comandi del topic webhook" />
</div>
<p>
	Per mantenere invece il topic sigillato end-to-end, esegui <code>whsp bridge</code> accanto all’app: accetta il
	formato di ntfy e sigilla ogni messaggio su quella macchina con una chiave di pubblicazione. La sua <RepoLink
		path="docs/BRIDGE.md"
	>
		guida
	</RepoLink> ha i dettagli e un’immagine Docker.
</p>

<h2 id="more">Server, log e aggiornamenti</h2>
<ul>
	<li>
		<strong>Un altro server:</strong> <code>whsp login --server https://whsp.example.com</code>, oppure
		<code>WHSP_SERVER</code>; whsp.dev se non indichi altro.
	</li>
	<li>
		<strong>Perché un comando non è riuscito:</strong> <code>WHSP_LOG=debug</code> stampa cosa ha fatto, senza chiavi né token.
	</li>
	<li>
		<strong>Codici di uscita:</strong> <code>0</code> fatto, <code>1</code> rifiutato o server non raggiungibile,
		<code>2</code> un errore nel comando.
	</li>
	<li>
		<strong>Aggiornamenti:</strong> nello stesso modo in cui l’hai installata (<code>brew upgrade whsp</code>, apt, dnf,
		il tuo helper AUR). Quando un server richiede una versione più recente di whsp, la CLI te lo dice e ti dà il
		comando.
	</li>
</ul>
