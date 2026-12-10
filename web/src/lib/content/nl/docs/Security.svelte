<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// The security model in plain words. Every fact here comes from docs/ARCHITECTURE.md (Security model) and docs/PROTOCOL.md:
	// change this page with them, and with the privacy policy, which says the same for whsp.dev.
</script>

<p>
	Een bericht wordt verzegeld op de machine die het verstuurt en alleen op je apparaten geopend. De server daartussen
	bewaart en stuurt iets door dat hij niet kan openen, of het nu whsp.dev is of een server van jezelf.
</p>

<h2 id="sealed">Verzegeld waar ze verstuurd worden</h2>
<p>
	Elk topic heeft zijn eigen sleutelpaar. <code>whsp pub</code> verzegelt een bericht met de publieke sleutel van het topic
	voordat het de machine verlaat; alleen de geheime sleutel van het topic opent het, en die sleutel staat in je kluis, op
	je apparaten. De server krijgt een envelop: voor welk topic die is, hoe dringend, hoe lang hij bewaard moet worden en bytes
	die de server niet kan lezen.
</p>

<h2 id="server">Wat de server ziet</h2>
<TableScroll label="Wat de server ziet en nooit ziet">
	<table>
		<thead>
			<tr><th scope="col">De server ziet</th><th scope="col">Hij ziet nooit</th></tr>
		</thead>
		<tbody>
			<tr><td>Welke topics van jou zijn, als ID’s</td><td>De namen van je topics</td></tr>
			<tr>
				<td>Wanneer elk bericht binnenkomt, de grootte, de prioriteit en hoe lang het bewaard moet worden</td>
				<td>Wat de berichten van een verzegeld topic zeggen</td>
			</tr>
			<tr>
				<td>Je e-mailadres, en wanneer elk van je apparaten is toegevoegd en voor het laatst actief was</td>
				<td>Je wachtwoord, je herstelsleutel of de namen van je apparaten</td>
			</tr>
			<tr>
				<td>De adressen van waaruit je apparaten verbinding maken</td>
				<td>Een sleutel die een bericht of je kluis opent</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Dat is zo ontworpen: de prioriteit staat erbuiten zodat dringende berichten voorgaan, en de bewaartijd zodat de server
	weet wanneer hij het bericht moet verwijderen. Maakt het voor jou uit wat de timing van een topic zou verraden, splits
	het dan in twee topics.
</p>

<h2 id="password">Je wachtwoord en sleutels</h2>
<p>
	Je wachtwoord verlaat je apparaat nooit. Het wordt daar omgezet in sleutels: de ene bewijst dat jij het bent, de
	andere ontgrendelt je <strong>kluis</strong>, waarin de namen en sleutels van je topics versleuteld bewaard worden. De
	server bewaart de kluis en kan hem niet openen; zo krijgt een nieuw apparaat elk topic zodra je inlogt.
</p>
<p>
	De <strong>herstelsleutel</strong> die je bij het registreren te zien krijgt, opent dezelfde kluis. Bewaar hem: als je je
	wachtwoord vergeet, kom je er weer mee binnen zonder iets kwijt te raken. Zonder een van beide kan niemand je kluis openen,
	wij ook niet.
</p>
<p>
	Ook bij het inloggen van de CLI typ je je wachtwoord niet in een terminal: <code>whsp login</code> toont een link, en de
	webapp waarin je bent ingelogd verzegelt de sessie voor die ene machine zodra je goedkeurt.
</p>

<h2 id="machines">Sleutels voor machines</h2>
<p>
	Een server of een cronjob heeft je account niet nodig. Geef hem de <strong>publicatiesleutel</strong> (<code>
		whsp_pub_…
	</code>) van een topic: daarmee kan hij naar dat topic versturen en verder niets. Lekt die uit, dan kan iemand naar
	dat topic versturen, maar het niet lezen en ook niets anders; verwijder het topic, maak een nieuw en geef de machine
	de sleutel daarvan.
</p>

<h2 id="webhooks">Webhook-topics</h2>
<p>
	Sommige apps kunnen alleen een URL aanroepen. Voor hen kun je van een topic een <strong>webhook-topic</strong> maken,
	een keuze die je maakt bij het toevoegen en die blijft zolang het topic bestaat. De berichten ervan bereiken de server
	zoals ze verstuurd zijn, en de server verzegelt elk bericht zodra het binnenkomt en bewaart alleen de verzegelde
	kopie. De server ziet dus wel wat die berichten zeggen, op weg naar binnen, en nooit wat de berichten van een
	verzegeld topic zeggen. Wie de URL heeft, kan naar het topic versturen: een nieuwe URL zet de oude meteen buiten
	werking. Om zo’n app end-to-end verzegeld te houden, draai je <code>whsp bridge</code> ernaast (<a
		class="link-quiet"
		href={siteHref('/docs/cli')}
	>
		De CLI gebruiken
	</a>).
</p>

<h2 id="notifications">Meldingen</h2>
<p>
	Om een telefoon of browser te bereiken terwijl de app gesloten is, vraagt de server Apple, Google of de maker van de
	browser om hem wakker te maken. Zij komen te weten dat er iets is binnengekomen en wanneer, nooit wat: het bericht
	erin blijft verzegeld tot je apparaat het opent. Meldingen in een browser staan uit tot je ze aanzet.
</p>

<h2 id="check">Controleer het zelf</h2>
<p>
	De broncode van whsp is openbaar. Het <RepoLink path="docs/ARCHITECTURE.md#security-model">
		beveiligingsmodel
	</RepoLink>
	bevat elk detail van wat hierboven staat, en het <RepoLink path="docs/PROTOCOL.md">protocol</RepoLink> de versleuteling,
	met testvectoren die elke client doorstaat.
</p>
