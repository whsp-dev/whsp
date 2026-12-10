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
	Verstuur vanuit scripts, cron en CI, en lees in een terminal. De CLI draait op macOS (Apple silicon) en Linux (x64 en
	arm64); gebruik op Windows de webapp of draai de Linux-CLI in WSL.
</p>

<h2 id="install">Installeren</h2>
<h3>macOS, of Linux met Homebrew</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Homebrew-commando kopiëren" /></div>
<h3>Debian en Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="apt-commando’s kopiëren" /></div>
<h3>Fedora, RHEL, Rocky Linux en AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="dnf-commando’s kopiëren" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="AUR-commando kopiëren" /></div>
<h3>Al het andere: het release-archief</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Commando’s voor het Linux-archief kopiëren" /></div>
<p>Op een Mac zonder Homebrew:</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="Commando’s voor het macOS-archief kopiëren" /></div>

<h2 id="sign-in">Inloggen</h2>
<p>
	<code>whsp login</code> print een link en probeert die te openen. Open hem waar je bent ingelogd in de webapp,
	controleer of de code overeenkomt en keur goed: in de terminal typ je geen wachtwoord. <code>whsp whoami</code> laat
	zien bij welk account en welke server deze machine is ingelogd, en <code>whsp logout</code> logt hem uit.
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="Inlogcommando kopiëren" /></div>

<h2 id="topics">Topics</h2>
<p>
	Een topic is waar berichten naartoe gaan: één voor back-ups, één voor de voordeur. Topics staan in je kluis, dus elk
	apparaat waarop je inlogt heeft ze.
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="Topiccommando’s kopiëren" />
</div>
<p>
	Dempen haalt een topic uit <code>whsp sub</code> zonder topic, uit “Alle niet-gedempte” in je postvak en uit de meldingen,
	op elk apparaat; de berichten komen nog steeds binnen. Een topic verwijderen wist de berichten ervan van de server en maakt
	de sleutels ervan onbruikbaar.
</p>

<h2 id="send">Versturen</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="Verzendcommando’s kopiëren" />
</div>
<p>Zonder bericht leest <code>pub</code> het uit de invoer.</p>
<TableScroll label="Opties voor whsp pub">
	<table>
		<thead>
			<tr><th scope="col">Optie</th><th scope="col">Wat het doet</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>Een titel boven de tekst</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					<code>1</code> tot en met <code>5</code>, of <code>min</code>, <code>low</code>, <code>default</code>,
					<code>high</code>, <code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>Tags: herhaal de optie, of scheid ze met komma’s</td></tr>
			<tr><td><code>--click</code></td><td>Een link die de melding opent</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>Een knop die een link opent, maximaal drie</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					Hoe lang de server het bewaart: <code>1h</code> tot <code>7d</code>, <code>3d</code> tenzij je iets anders
					opgeeft. Een server bewaart niets langer dan hij toestaat, en <code>pub</code> zegt wanneer het verloopt.
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">Vanaf een server, cron of CI</h2>
<p>
	Een machine die alleen verstuurt, heeft je account niet nodig: geef hem de <strong>publicatiesleutel</strong> van het topic,
	die naar dat topic kan versturen maar het niet kan lezen. Op je eigen machine:
</p>
<div class="mt-3">
	<CodeBlock code="whsp topics key backups > backups.env" label="Publicatiesleutelcommando kopiëren" />
</div>
<p>
	Gebruik het bestand dan waar de taak draait: een <code>EnvironmentFile</code> van systemd, een <code>--env-file</code>
	van Docker, een CI-secret, of in een shell:
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="Commando’s voor de server kopiëren" />
</div>
<p>
	Een machine die maar één topic leest, zoals een scherm met waarschuwingen, krijgt in plaats daarvan de geheime
	sleutel:
	<code>whsp topics key backups --secret</code>. Bewaar sleutels in een bestand of een variabele in plaats van op de
	opdrachtregel, waar ze in de geschiedenis van je shell zouden blijven staan.
</p>

<h2 id="read">Lezen</h2>
<p>
	<code>whsp sub</code> print wat er is opgeslagen en wacht dan op nieuwe berichten. Met een topic alleen dat ene; zonder
	elk topic dat je niet hebt gedempt, waarbij elke regel zegt welk.
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="Leescommando kopiëren" /></div>
<TableScroll label="Opties voor whsp sub">
	<table>
		<thead>
			<tr><th scope="col">Optie</th><th scope="col">Wat het doet</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>Print wat er is opgeslagen en stopt dan</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>Stopt na zoveel berichten</td></tr>
			<tr><td><code>--json</code></td><td>Eén JSON-object per regel, voor scripts</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>Verwijdert elk bericht van de server zodra het getoond is, voor een topic dat alleen deze machine leest</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	De server bewaart elk bericht tot de tijd ervan om is, afgeleverd of niet, zodat een apparaat dat offline was alles
	inhaalt zodra het terug is.
</p>

<h2 id="webhooks">Apps die alleen een URL kunnen aanroepen</h2>
<p>
	Home Assistant, Uptime Kuma, een router: alles met een ntfy-instelling of een webhook kan posten naar een <strong>
		webhook-topic
	</strong>. De server verzegelt elk bericht ervan zodra het binnenkomt (<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		hoe je berichten privé blijven
	</a>).
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="Webhook-topiccommando’s kopiëren" />
</div>
<p>
	Wil je het topic in plaats daarvan end-to-end verzegeld houden, draai dan <code>whsp bridge</code> naast de app: die
	neemt het formaat van ntfy aan en verzegelt elk bericht op die machine met een publicatiesleutel. De <RepoLink
		path="docs/BRIDGE.md"
	>
		handleiding
	</RepoLink> bevat de details en een Docker-image.
</p>

<h2 id="more">Servers, logs en updates</h2>
<ul>
	<li>
		<strong>Een andere server:</strong> <code>whsp login --server https://whsp.example.com</code>, of
		<code>WHSP_SERVER</code>; whsp.dev tenzij je iets anders opgeeft.
	</li>
	<li>
		<strong>Waarom een commando mislukte:</strong> <code>WHSP_LOG=debug</code> print wat het deed, zonder sleutels of tokens.
	</li>
	<li>
		<strong>Exitcodes:</strong> <code>0</code> klaar, <code>1</code> geweigerd of de server was niet bereikbaar,
		<code>2</code> een fout in het commando.
	</li>
	<li>
		<strong>Bijwerken:</strong> zoals je hem hebt geïnstalleerd (<code>brew upgrade whsp</code>, apt, dnf, je
		AUR-helper). Als een server een nieuwere whsp nodig heeft, meldt de CLI dat en geeft hij het commando.
	</li>
</ul>
