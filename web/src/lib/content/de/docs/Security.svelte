<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// The security model in plain words. Every fact here comes from docs/ARCHITECTURE.md (Security model) and docs/PROTOCOL.md:
	// change this page with them, and with the privacy policy, which says the same for whsp.dev.
</script>

<p>
	Eine Nachricht wird auf dem Rechner versiegelt, der sie sendet, und nur auf deinen Geräten geöffnet. Der Server
	dazwischen speichert und leitet etwas weiter, das er nicht öffnen kann, ob es whsp.dev ist oder ein eigener Server.
</p>

<h2 id="sealed">Versiegelt, wo sie gesendet werden</h2>
<p>
	Jedes Topic hat sein eigenes Schlüsselpaar. <code>whsp pub</code> versiegelt eine Nachricht mit dem öffentlichen Schlüssel
	des Topics, bevor sie den Rechner verlässt; nur der Geheimschlüssel des Topics öffnet sie, und dieser Schlüssel liegt in
	deinem Tresor, auf deinen Geräten. Der Server bekommt einen Umschlag: für welches Topic er ist, wie dringend er ist, wie
	lange er aufbewahrt werden soll, und Bytes, die er nicht lesen kann.
</p>

<h2 id="server">Was der Server sieht</h2>
<TableScroll label="Was der Server sieht und nie sieht">
	<table>
		<thead>
			<tr><th scope="col">Der Server sieht</th><th scope="col">Er sieht nie</th></tr>
		</thead>
		<tbody>
			<tr><td>Welche Topics deine sind, als IDs</td><td>Die Namen deiner Topics</td></tr>
			<tr>
				<td>Wann jede Nachricht ankommt, ihre Größe, ihre Priorität und wie lange sie aufbewahrt wird</td>
				<td>Was in den Nachrichten eines versiegelten Topics steht</td>
			</tr>
			<tr>
				<td>Deine E-Mail-Adresse und wann jedes deiner Geräte hinzugefügt wurde und zuletzt aktiv war</td>
				<td>Dein Passwort, dein Wiederherstellungsschlüssel oder die Namen deiner Geräte</td>
			</tr>
			<tr>
				<td>Die Adressen, von denen aus sich deine Geräte verbinden</td>
				<td>Irgendein Schlüssel, der eine Nachricht oder deinen Tresor öffnet</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Das ist Absicht: Die Priorität bleibt außen, damit dringende Nachrichten zuerst zugestellt werden, und die
	Aufbewahrungsdauer, damit der Server weiß, wann er die Nachricht löschen muss. Wenn es dir wichtig ist, was das Timing
	eines Topics verraten würde, teile es in zwei Topics auf.
</p>

<h2 id="password">Dein Passwort und deine Schlüssel</h2>
<p>
	Dein Passwort verlässt nie dein Gerät. Dort wird es in Schlüssel umgewandelt: Einer beweist, dass du es bist, der
	andere entsperrt deinen <strong>Tresor</strong>, in dem die Namen und Schlüssel deiner Topics verschlüsselt liegen.
	Der Server speichert den Tresor und kann ihn nicht öffnen; so bekommt ein neues Gerät jedes Topic, wenn du dich
	anmeldest.
</p>
<p>
	Der <strong>Wiederherstellungsschlüssel</strong>, der dir bei der Registrierung angezeigt wird, öffnet denselben
	Tresor. Bewahre ihn auf: Vergisst du dein Passwort, kommst du damit wieder hinein, ohne etwas zu verlieren. Ohne
	beides kann niemand deinen Tresor öffnen, auch wir nicht.
</p>
<p>
	Auch beim Anmelden der CLI tippst du dein Passwort nicht in ein Terminal: <code>whsp login</code> zeigt einen Link, und
	die Web-App, in der du angemeldet bist, versiegelt die Sitzung für genau diesen Rechner, sobald du sie bestätigst.
</p>

<h2 id="machines">Schlüssel für Rechner</h2>
<p>
	Ein Server oder ein Cron-Job braucht dein Konto nicht. Gib ihm den <strong>Sendeschlüssel</strong> eines Topics (<code>
		whsp_pub_…
	</code>): Er kann an dieses Topic senden und sonst nichts. Gelangt er nach außen, kann jemand an dieses Topic senden,
	es aber weder lesen noch sonst etwas; lösche das Topic, lege ein neues an und gib dem Rechner dessen Schlüssel.
</p>

<h2 id="webhooks">Webhook-Topics</h2>
<p>
	Manche Apps können nur eine URL aufrufen. Für sie kannst du ein Topic zum <strong>Webhook-Topic</strong> machen: Das
	entscheidest du beim Hinzufügen, und es bleibt so, solange es das Topic gibt. Seine Nachrichten erreichen den Server
	so, wie sie gesendet wurden, und der Server versiegelt jede in dem Moment, in dem sie ankommt, und behält nur die
	versiegelte Kopie. Der Server sieht also auf ihrem Weg hinein, was in diesen Nachrichten steht, aber nie, was in denen
	eines versiegelten Topics steht. Wer die URL hat, kann an das Topic senden: Eine neue URL legt die alte sofort still.
	Um eine solche App Ende-zu-Ende versiegelt zu halten, starte <code>whsp bridge</code> daneben (<a
		class="link-quiet"
		href={siteHref('/docs/cli')}
	>
		Die CLI nutzen
	</a>).
</p>

<h2 id="notifications">Benachrichtigungen</h2>
<p>
	Um ein Handy oder einen Browser zu erreichen, während die App geschlossen ist, bittet der Server Apple, Google oder
	den Hersteller des Browsers, es aufzuwecken. Sie erfahren, dass etwas angekommen ist und wann, aber nie, was: Die
	Nachricht darin bleibt versiegelt, bis dein Gerät sie öffnet. Benachrichtigungen im Browser sind aus, bis du sie
	einschaltest.
</p>

<h2 id="check">Prüf es selbst</h2>
<p>
	Der Quellcode von whsp ist veröffentlicht. Das <RepoLink path="docs/ARCHITECTURE.md#security-model">
		Sicherheitsmodell
	</RepoLink> enthält jedes Detail des oben Beschriebenen und das <RepoLink path="docs/PROTOCOL.md">Protokoll</RepoLink> die
	Verschlüsselung, mit Testvektoren, die jeder Client besteht.
</p>
