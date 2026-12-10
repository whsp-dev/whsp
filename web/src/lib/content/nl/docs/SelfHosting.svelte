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
	De meeste mensen hoeven dat niet: whsp.dev is gratis en kan de berichten van een verzegeld topic net zo min lezen als
	een server van jezelf (<a class="link-quiet" href={siteHref('/docs/security')}>hoe je berichten privé blijven</a>).
	Draai je graag je eigen server, dan is het dezelfde server als whsp.dev, met je eigen limieten, voor persoonlijk en
	ander niet-commercieel gebruik.
</p>

<h2 id="need">Wat je nodig hebt</h2>
<ul>
	<li>Een Linux-machine met glibc en SQLite 3.40 of nieuwer, x64 of arm64: getest op Debian 13 en Raspberry Pi OS</li>
	<li>Een domein met HTTPS vóór de server: een reverse proxy of een tunnel op dezelfde machine</li>
	<li>Voorlopig een Mac om hem op te bouwen: er is nog geen kant-en-klare server om te downloaden</li>
</ul>

<h2 id="install">Installeren</h2>
<p>
	Vanuit een kopie van de <RepoLink>broncode</RepoLink> op je Mac bouwt dit de server en de webapp, installeert ze als systemd-service
	en vraagt om <code>sudo</code> op de machine:
</p>
<div class="mt-3">
	<CodeBlock code={install} label="Installatiecommando’s kopiëren" />
</div>
<p>
	De eerste installatie start hem niet: vul eerst <code>/etc/whsp.env</code> in, gemaakt op basis van
	<RepoLink path="deploy/whsp.env.example">het voorbeeld</RepoLink>. Hij draait als eigen gebruiker, bewaart zijn
	database in <code>/var/lib/whsp</code> en luistert op <code>127.0.0.1</code> voor je proxy. Voer je
	<code>push.sh</code> opnieuw uit, dan werkt dat hem bij en blijven je instellingen en gegevens behouden.
</p>

<h2 id="settings">Instellingen</h2>
<TableScroll label="De belangrijkste instellingen">
	<table>
		<thead>
			<tr><th scope="col">Instelling</th><th scope="col">Wat het doet</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td><code>false</code> zodra je eigen account bestaat, zodat niemand anders zich registreert</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TOPICS</code></td>
				<td>Het maximale aantal topics per account: <code>100</code> tenzij ingesteld</td>
			</tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>
					Het maximale aantal berichten dat de topics van een account per dag aannemen: geen limiet tenzij ingesteld
				</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TTL</code></td>
				<td>Hoe lang een bericht maximaal bewaard wordt: <code>7d</code> tenzij ingesteld</td>
			</tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>Het adres van je proxy (<code>127.0.0.1</code>), zodat elke client zijn eigen snelheidslimieten krijgt</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>Alle instellingen staan in <RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">het protocol</RepoLink>.</p>

<h2 id="use">Gebruiken</h2>
<p>
	Registreer je in de webapp ervan, op <code>/app</code> van je domein, en richt de CLI er dan op:
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="Inlogcommando kopiëren" />
</div>
<p>
	De telefoonapps gebruiken voorlopig whsp.dev: je eigen server erin kiezen komt eraan. Browsers krijgen meldingen van
	je server zoals van whsp.dev.
</p>

<h2 id="backups">Back-ups</h2>
<p>
	Bewaar <code>/etc/whsp.env</code> en een kopie van de database die is gemaakt terwijl hij draait, nooit het live
	bestand. Als de gebruiker <code>whsp</code>:
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="Back-upcommando kopiëren" />
</div>
