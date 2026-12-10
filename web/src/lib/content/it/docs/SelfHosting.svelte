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
	Alla maggior parte delle persone non serve: whsp.dev è gratuito, e non può leggere i messaggi di un topic sigillato
	più di quanto potrebbe farlo un server tuo (<a class="link-quiet" href={siteHref('/docs/security')}>
		come i tuoi messaggi restano privati
	</a>). Se ti piace gestirne uno tuo, è lo stesso server che gira su whsp.dev, con i tuoi limiti, per uso personale e
	altri usi non commerciali.
</p>

<h2 id="need">Cosa ti serve</h2>
<ul>
	<li>
		Una macchina Linux con glibc e SQLite 3.40 o successivo, x64 o arm64: è provato su Debian 13 e Raspberry Pi OS
	</li>
	<li>Un dominio con HTTPS davanti al server: un reverse proxy o un tunnel sulla stessa macchina</li>
	<li>Un Mac su cui compilarlo, per ora: non c’è ancora un server pronto da scaricare</li>
</ul>

<h2 id="install">Installazione</h2>
<p>
	Da una copia del <RepoLink>codice sorgente</RepoLink> sul tuo Mac, questo compila il server e la web app, li installa come
	servizio systemd e chiede <code>sudo</code> sulla macchina:
</p>
<div class="mt-3">
	<CodeBlock code={install} label="Copia i comandi di installazione" />
</div>
<p>
	La prima installazione non lo avvia: prima completa <code>/etc/whsp.env</code>, partendo
	<RepoLink path="deploy/whsp.env.example">dall’esempio</RepoLink>. Gira con un proprio utente, tiene il database in
	<code>/var/lib/whsp</code> e ascolta su <code>127.0.0.1</code> per il tuo proxy. Eseguire di nuovo
	<code>push.sh</code>
	lo aggiorna e mantiene impostazioni e dati.
</p>

<h2 id="settings">Impostazioni</h2>
<TableScroll label="Le impostazioni principali">
	<table>
		<thead>
			<tr><th scope="col">Impostazione</th><th scope="col">Cosa fa</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td><code>false</code> una volta creato il tuo account, così nessun altro può registrarsi</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TOPICS</code></td>
				<td>Il numero massimo di topic per account: <code>100</code> se non impostato</td>
			</tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>
					Il numero massimo di messaggi che i topic di un account ricevono in un giorno: nessun limite se non impostato
				</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TTL</code></td>
				<td>Il tempo massimo per cui un messaggio viene conservato: <code>7d</code> se non impostato</td>
			</tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>L’indirizzo del tuo proxy (<code>127.0.0.1</code>), così ogni client ha i propri limiti di frequenza</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>Tutte le impostazioni sono nel <RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">protocollo</RepoLink>.</p>

<h2 id="use">Utilizzo</h2>
<p>
	Registrati nella sua web app, su <code>/app</code> del tuo dominio, poi indirizza la CLI verso di esso:
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="Copia il comando di accesso" />
</div>
<p>
	Per ora le app per telefono usano whsp.dev: la possibilità di scegliere un server tuo arriverà. I browser ricevono le
	notifiche dal tuo server come da whsp.dev.
</p>

<h2 id="backups">Backup</h2>
<p>
	Conserva <code>/etc/whsp.env</code> e una copia del database fatta mentre è in esecuzione, mai il file attivo. Come
	utente <code>whsp</code>:
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="Copia il comando di backup" />
</div>
