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
	Sende aus Skripten, Cron und CI, und lies im Terminal. Die CLI läuft unter macOS (Apple silicon) und Linux (x64 und
	arm64); unter Windows nutzt du die Web-App oder führst die Linux-CLI in WSL aus.
</p>

<h2 id="install">Installation</h2>
<h3>macOS oder Linux mit Homebrew</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Homebrew-Befehl kopieren" /></div>
<h3>Debian und Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="apt-Befehle kopieren" /></div>
<h3>Fedora, RHEL, Rocky Linux und AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="dnf-Befehle kopieren" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="AUR-Befehl kopieren" /></div>
<h3>Alles andere: das Release-Archiv</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Befehle für das Linux-Archiv kopieren" /></div>
<p>Auf einem Mac ohne Homebrew:</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="Befehle für das macOS-Archiv kopieren" /></div>

<h2 id="sign-in">Anmelden</h2>
<p>
	<code>whsp login</code> gibt einen Link aus und versucht, ihn zu öffnen. Öffne ihn dort, wo du in der Web-App
	angemeldet bist, prüfe, ob der Code übereinstimmt, und bestätige: Im Terminal wird kein Passwort eingegeben.
	<code>whsp whoami</code> zeigt, bei welchem Konto und Server dieser Rechner angemeldet ist, und
	<code>whsp logout</code> meldet ihn ab.
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="Anmeldebefehl kopieren" /></div>

<h2 id="topics">Topics</h2>
<p>
	Ein Topic ist der Ort, an den Nachrichten gehen: eines für Backups, eines für die Haustür. Topics liegen in deinem
	Tresor, also hat jedes Gerät, auf dem du dich anmeldest, sie auch.
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="Topic-Befehle kopieren" />
</div>
<p>
	Stummschalten nimmt ein Topic aus <code>whsp sub</code> ohne Topic, aus „Alle nicht stummgeschalteten“ im Posteingang und
	aus den Benachrichtigungen heraus, auf jedem Gerät; seine Nachrichten kommen trotzdem an. Entfernen löscht die Nachrichten
	eines Topics vom Server, und seine Schlüssel funktionieren nicht mehr.
</p>

<h2 id="send">Senden</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="Sendebefehle kopieren" />
</div>
<p>Ohne Nachricht liest <code>pub</code> sie aus seiner Eingabe.</p>
<TableScroll label="Optionen für whsp pub">
	<table>
		<thead>
			<tr><th scope="col">Option</th><th scope="col">Was sie bewirkt</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>Ein Titel über dem Text</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					<code>1</code> bis <code>5</code> oder <code>min</code>, <code>low</code>, <code>default</code>,
					<code>high</code>, <code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>Tags: die Option wiederholen oder die Tags mit Kommas trennen</td></tr>
			<tr><td><code>--click</code></td><td>Ein Link, den die Benachrichtigung öffnet</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>Eine Schaltfläche, die einen Link öffnet, bis zu drei</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					Wie lange der Server sie aufbewahrt: <code>1h</code> bis <code>7d</code>, ohne Angabe <code>3d</code>. Ein
					Server bewahrt nichts länger auf, als er erlaubt, und <code>pub</code> gibt aus, wann sie abläuft.
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">Von einem Server, aus Cron oder CI</h2>
<p>
	Ein Rechner, der nur sendet, braucht dein Konto nicht: Gib ihm den <strong>Sendeschlüssel</strong> des Topics, der an dieses
	Topic senden, es aber nicht lesen kann. Auf deinem Rechner:
</p>
<div class="mt-3">
	<CodeBlock code="whsp topics key backups > backups.env" label="Befehl für den Sendeschlüssel kopieren" />
</div>
<p>
	Nutze die Datei dann dort, wo der Job läuft: als systemd-<code>EnvironmentFile</code>, als Docker-<code>
		--env-file
	</code>, als CI-Secret oder in einer Shell:
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="Befehle für den Server kopieren" />
</div>
<p>
	Ein Rechner, der nur ein Topic liest, etwa ein Bildschirm mit Warnungen, bekommt stattdessen dessen Geheimschlüssel:
	<code>whsp topics key backups --secret</code>. Bewahre Schlüssel in einer Datei oder Variable auf statt auf der
	Befehlszeile, wo sie im Verlauf deiner Shell blieben.
</p>

<h2 id="read">Lesen</h2>
<p>
	<code>whsp sub</code> gibt aus, was gespeichert ist, und wartet dann auf neue Nachrichten. Mit einem Topic nur dieses; ohne
	jedes Topic, das du nicht stummgeschaltet hast, und jede Zeile sagt, aus welchem.
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="Lesebefehl kopieren" /></div>
<TableScroll label="Optionen für whsp sub">
	<table>
		<thead>
			<tr><th scope="col">Option</th><th scope="col">Was sie bewirkt</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>Ausgeben, was gespeichert ist, dann beenden</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>Nach so vielen Nachrichten beenden</td></tr>
			<tr><td><code>--json</code></td><td>Ein JSON-Objekt pro Zeile, für Skripte</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>Jede Nachricht nach dem Anzeigen vom Server löschen, für ein Topic, das nur dieser Rechner liest</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Der Server bewahrt jede Nachricht auf, bis ihre Zeit abgelaufen ist, ob zugestellt oder nicht. So holt ein Gerät, das
	offline war, alles nach, sobald es wieder da ist.
</p>

<h2 id="webhooks">Apps, die nur eine URL aufrufen können</h2>
<p>
	Home Assistant, Uptime Kuma, ein Router: Alles mit einer ntfy-Einstellung oder einem Webhook kann an ein <strong>
		Webhook-Topic
	</strong>
	senden. Der Server versiegelt jede seiner Nachrichten, sobald sie ankommt (<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		wie deine Nachrichten privat bleiben
	</a>).
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="Webhook-Topic-Befehle kopieren" />
</div>
<p>
	Um das Topic stattdessen Ende-zu-Ende versiegelt zu halten, starte <code>whsp bridge</code> neben der App: Es nimmt
	das Format von ntfy an und versiegelt jede Nachricht auf diesem Rechner mit einem Sendeschlüssel. Seine <RepoLink
		path="docs/BRIDGE.md"
	>
		Anleitung
	</RepoLink> enthält die Details und ein Docker-Image.
</p>

<h2 id="more">Server, Logs und Updates</h2>
<ul>
	<li>
		<strong>Ein anderer Server:</strong> <code>whsp login --server https://whsp.example.com</code> oder
		<code>WHSP_SERVER</code>; ohne Angabe whsp.dev.
	</li>
	<li>
		<strong>Warum ein Befehl fehlschlug:</strong> <code>WHSP_LOG=debug</code> gibt aus, was er getan hat, ohne Schlüssel oder
		Tokens.
	</li>
	<li>
		<strong>Exit-Codes:</strong> <code>0</code> erledigt, <code>1</code> abgelehnt oder der Server war nicht erreichbar,
		<code>2</code> ein Fehler im Befehl.
	</li>
	<li>
		<strong>Aktualisieren:</strong> so, wie du sie installiert hast (<code>brew upgrade whsp</code>, apt, dnf, dein
		AUR-Helper). Braucht ein Server ein neueres whsp, sagt die CLI das und nennt den Befehl.
	</li>
</ul>
