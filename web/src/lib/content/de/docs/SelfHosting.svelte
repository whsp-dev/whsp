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
	Die meisten brauchen das nicht: whsp.dev ist kostenlos und kann die Nachrichten eines versiegelten Topics genauso
	wenig lesen wie ein eigener Server (<a class="link-quiet" href={siteHref('/docs/security')}>
		wie deine Nachrichten privat bleiben
	</a>). Wenn du gern selbst betreibst: Es ist derselbe Server, der auch whsp.dev betreibt, mit deinen eigenen Limits,
	für persönliche und andere nicht kommerzielle Nutzung.
</p>

<h2 id="need">Was du brauchst</h2>
<ul>
	<li>
		Einen Linux-Rechner mit glibc und SQLite 3.40 oder neuer, x64 oder arm64: Getestet ist er unter Debian 13 und
		Raspberry Pi OS
	</li>
	<li>Eine Domain mit HTTPS vor dem Server: ein Reverse Proxy oder ein Tunnel auf demselben Rechner</li>
	<li>Vorerst einen Mac zum Bauen: Einen fertigen Server zum Herunterladen gibt es noch nicht</li>
</ul>

<h2 id="install">Installation</h2>
<p>
	Aus einer Kopie des <RepoLink>Quellcodes</RepoLink> auf deinem Mac baut das den Server und die Web-App, installiert sie
	als systemd-Dienst und fragt auf dem Rechner nach <code>sudo</code>:
</p>
<div class="mt-3">
	<CodeBlock code={install} label="Installationsbefehle kopieren" />
</div>
<p>
	Die erste Installation startet ihn nicht: Fülle zuerst <code>/etc/whsp.env</code> aus, angelegt nach
	<RepoLink path="deploy/whsp.env.example">dem Beispiel</RepoLink>. Er läuft als eigener Benutzer, speichert seine
	Datenbank in <code>/var/lib/whsp</code> und lauscht für deinen Proxy auf <code>127.0.0.1</code>. Ein erneuter Aufruf
	von
	<code>push.sh</code> aktualisiert ihn und behält deine Einstellungen und Daten.
</p>

<h2 id="settings">Einstellungen</h2>
<TableScroll label="Die wichtigsten Einstellungen">
	<table>
		<thead>
			<tr><th scope="col">Einstellung</th><th scope="col">Was sie bewirkt</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td><code>false</code>, sobald dein eigenes Konto existiert, damit sich niemand sonst registriert</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TOPICS</code></td><td>Höchstzahl an Topics pro Konto: ohne Angabe <code>100</code></td>
			</tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>Höchstzahl an Nachrichten, die die Topics eines Kontos pro Tag annehmen: ohne Angabe unbegrenzt</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TTL</code></td><td>
					Wie lange eine Nachricht höchstens aufbewahrt wird: ohne Angabe <code>7d</code>
				</td>
			</tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>Die Adresse deines Proxys (<code>127.0.0.1</code>), damit jeder Client eigene Rate-Limits bekommt</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Jede Einstellung steht in der <RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">
		Protokollbeschreibung
	</RepoLink>.
</p>

<h2 id="use">Nutzen</h2>
<p>
	Registriere dich in seiner Web-App unter <code>/app</code> deiner Domain und richte dann die CLI darauf aus:
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="Anmeldebefehl kopieren" />
</div>
<p>
	Die Handy-Apps nutzen vorerst whsp.dev: Einen eigenen Server darin auszuwählen, kommt noch. Browser bekommen
	Benachrichtigungen von deinem Server genauso wie von whsp.dev.
</p>

<h2 id="backups">Sichern</h2>
<p>
	Bewahre <code>/etc/whsp.env</code> auf und eine Kopie der Datenbank, die im laufenden Betrieb erstellt wurde, nie die
	aktive Datei. Als Benutzer <code>whsp</code>:
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="Backup-Befehl kopieren" />
</div>
