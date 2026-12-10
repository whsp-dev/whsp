<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// The security model in plain words. Every fact here comes from docs/ARCHITECTURE.md (Security model) and docs/PROTOCOL.md:
	// change this page with them, and with the privacy policy, which says the same for whsp.dev.
</script>

<p>
	Un messaggio viene sigillato sulla macchina che lo invia e aperto solo sui tuoi dispositivi. Il server in mezzo
	conserva e inoltra qualcosa che non può aprire, che sia whsp.dev o un server tuo.
</p>

<h2 id="sealed">Sigillati dove vengono inviati</h2>
<p>
	Ogni topic ha la sua coppia di chiavi. <code>whsp pub</code> sigilla un messaggio con la chiave pubblica del topic prima
	che lasci la macchina; solo la chiave segreta del topic lo apre, e quella chiave è nella tua cassaforte, sui tuoi dispositivi.
	Il server riceve una busta: a quale topic è destinata, quanto è urgente, per quanto conservarla e byte che non può leggere.
</p>

<h2 id="server">Cosa vede il server</h2>
<TableScroll label="Cosa vede il server e cosa non vede mai">
	<table>
		<thead>
			<tr><th scope="col">Il server vede</th><th scope="col">Non vede mai</th></tr>
		</thead>
		<tbody>
			<tr><td>Quali topic sono tuoi, come id</td><td>I nomi dei tuoi topic</td></tr>
			<tr>
				<td>Quando arriva ogni messaggio, la sua dimensione, la sua priorità e per quanto conservarlo</td>
				<td>Cosa dicono i messaggi di un topic sigillato</td>
			</tr>
			<tr>
				<td>La tua email, e quando ciascuno dei tuoi dispositivi è stato aggiunto ed è stato attivo l’ultima volta</td>
				<td>La tua password, la tua chiave di recupero o i nomi dei tuoi dispositivi</td>
			</tr>
			<tr>
				<td>Gli indirizzi da cui si connettono i tuoi dispositivi</td>
				<td>Qualsiasi chiave che apra un messaggio o la tua cassaforte</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	È voluto: la priorità resta fuori perché i messaggi urgenti passino per primi, e la durata di conservazione perché il
	server sappia quando eliminare il messaggio. Se ti importa cosa potrebbero rivelare i tempi di un topic, dividilo in
	due topic.
</p>

<h2 id="password">La tua password e le chiavi</h2>
<p>
	La tua password non lascia mai il tuo dispositivo. Lì viene trasformata in chiavi: una dimostra che sei tu, l’altra
	sblocca la tua <strong>cassaforte</strong>, dove sono conservati, crittografati, i nomi e le chiavi dei tuoi topic. Il
	server conserva la cassaforte e non può aprirla: è così che un nuovo dispositivo riceve tutti i topic quando accedi.
</p>
<p>
	La <strong>chiave di recupero</strong> che ti viene mostrata alla registrazione apre la stessa cassaforte. Conservala: se
	dimentichi la password, ti fa rientrare senza perdere nulla. Senza nessuna delle due, nessuno può aprire la tua cassaforte,
	nemmeno noi.
</p>
<p>
	Anche per far accedere la CLI non digiti la password in un terminale: <code>whsp login</code> mostra un link, e la web app
	in cui hai effettuato l’accesso sigilla la sessione per quella sola macchina, una volta che approvi.
</p>

<h2 id="machines">Chiavi per le macchine</h2>
<p>
	Un server o un job cron non ha bisogno del tuo account. Dagli la <strong>chiave di pubblicazione</strong> di un topic
	(<code>whsp_pub_…</code>): può inviare a quel topic e a nient’altro. Se trapela, qualcuno può inviare a quel topic, ma
	non può leggerlo né leggere altro; elimina il topic, creane uno nuovo e dai alla macchina la sua chiave.
</p>

<h2 id="webhooks">Topic webhook</h2>
<p>
	Alcune app possono solo chiamare un URL. Per loro puoi fare di un topic un <strong>topic webhook</strong>, una scelta
	che fai quando lo aggiungi e che resta per tutta la sua vita. I suoi messaggi arrivano al server così come sono stati
	inviati, e il server sigilla ciascuno nel momento in cui arriva e conserva solo la copia sigillata. Quindi il server
	vede cosa dicono quei messaggi, mentre arrivano, e mai quelli di un topic sigillato. Chi ha l’URL può inviare al
	topic: un nuovo URL disattiva subito quello vecchio. Per mantenere un’app del genere sigillata end-to-end, esegui
	<code>whsp bridge</code> accanto a essa (<a class="link-quiet" href={siteHref('/docs/cli')}> Usare la CLI </a>).
</p>

<h2 id="notifications">Notifiche</h2>
<p>
	Per raggiungere un telefono o un browser mentre la sua app è chiusa, il server chiede ad Apple, a Google o al
	produttore del browser di risvegliarlo. Questi sanno che è arrivato qualcosa e quando, mai cosa: il messaggio
	all’interno resta sigillato finché il tuo dispositivo non lo apre. Le notifiche in un browser restano disattivate
	finché non le attivi.
</p>

<h2 id="check">Verifica tu stesso</h2>
<p>
	Il codice sorgente di whsp è pubblico. Il <RepoLink path="docs/ARCHITECTURE.md#security-model">
		modello di sicurezza
	</RepoLink> contiene ogni dettaglio di quanto sopra, e il <RepoLink path="docs/PROTOCOL.md">protocollo</RepoLink> la crittografia,
	con vettori di test che ogni client supera.
</p>
