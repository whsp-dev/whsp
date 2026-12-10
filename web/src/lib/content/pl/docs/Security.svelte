<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// The security model in plain words. Every fact here comes from docs/ARCHITECTURE.md (Security model) and docs/PROTOCOL.md:
	// change this page with them, and with the privacy policy, which says the same for whsp.dev.
</script>

<p>
	Wiadomość jest pieczętowana na maszynie, która ją wysyła, i otwierana tylko na twoich urządzeniach. Serwer pośrodku
	przechowuje i przekazuje coś, czego nie może otworzyć, niezależnie od tego, czy to whsp.dev, czy twój własny serwer.
</p>

<h2 id="sealed">Pieczętowane tam, skąd są wysyłane</h2>
<p>
	Każdy temat ma własną parę kluczy. <code>whsp pub</code> pieczętuje wiadomość kluczem publicznym tematu, zanim opuści ona
	maszynę; otwiera ją tylko klucz tajny tematu, a ten klucz jest w twoim sejfie, na twoich urządzeniach. Serwer dostaje kopertę:
	dla którego tematu jest, jak pilna jest wiadomość, jak długo ją przechowywać, oraz bajty, których nie może przeczytać.
</p>

<h2 id="server">Co widzi serwer</h2>
<TableScroll label="Co serwer widzi, a czego nigdy nie widzi">
	<table>
		<thead>
			<tr><th scope="col">Serwer widzi</th><th scope="col">Nigdy nie widzi</th></tr>
		</thead>
		<tbody>
			<tr><td>Które tematy są twoje, jako identyfikatory</td><td>Nazw twoich tematów</td></tr>
			<tr>
				<td>Kiedy przychodzi każda wiadomość, jej rozmiar, priorytet i jak długo ją przechowywać</td>
				<td>Treści wiadomości zapieczętowanego tematu</td>
			</tr>
			<tr>
				<td>Twój e-mail oraz kiedy każde z twoich urządzeń zostało dodane i kiedy było ostatnio aktywne</td>
				<td>Twojego hasła, twojego klucza odzyskiwania ani nazw twoich urządzeń</td>
			</tr>
			<tr>
				<td>Adresy, z których łączą się twoje urządzenia</td>
				<td>Żadnego klucza, który otwiera wiadomość lub twój sejf</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Tak to zaprojektowano: priorytet jest na zewnątrz, żeby pilne wiadomości szły pierwsze, a czas przechowywania, żeby
	serwer wiedział, kiedy usunąć wiadomość. Jeśli ma dla ciebie znaczenie, co mogłyby zdradzić pory wiadomości w temacie,
	podziel go na dwa tematy.
</p>

<h2 id="password">Twoje hasło i klucze</h2>
<p>
	Twoje hasło nigdy nie opuszcza twojego urządzenia. Tam jest zamieniane na klucze: jeden potwierdza, że to ty, drugi
	odblokowuje twój <strong>sejf</strong>, w którym zaszyfrowane są przechowywane nazwy i klucze twoich tematów. Serwer
	przechowuje sejf i nie może go otworzyć; dzięki temu nowe urządzenie dostaje wszystkie tematy, gdy się na nim
	zalogujesz.
</p>
<p>
	<strong>Klucz odzyskiwania</strong> pokazany przy rejestracji otwiera ten sam sejf. Zachowaj go: jeśli zapomnisz hasła,
	pozwoli ci wrócić bez utraty czegokolwiek. Bez żadnego z nich nikt nie otworzy twojego sejfu, łącznie z nami.
</p>
<p>
	Logując CLI, też nie wpisujesz hasła w terminalu: <code>whsp login</code> pokazuje link, a aplikacja webowa, w której jesteś
	zalogowany, pieczętuje sesję dla tej jednej maszyny, gdy ją zatwierdzisz.
</p>

<h2 id="machines">Klucze dla maszyn</h2>
<p>
	Serwer ani zadanie crona nie potrzebują twojego konta. Daj im <strong>klucz publikacji</strong> (<code>
		whsp_pub_…
	</code>) tematu: pozwala wysyłać do tego tematu i nic więcej. Jeśli wycieknie, ktoś będzie mógł wysyłać do tego
	tematu, ale nie przeczyta go ani niczego innego; usuń temat, utwórz nowy i daj maszynie jego klucz.
</p>

<h2 id="webhooks">Tematy webhook</h2>
<p>
	Niektóre aplikacje potrafią tylko wywołać URL. Dla nich możesz zrobić z tematu <strong>temat webhook</strong>:
	wybierasz to przy dodawaniu tematu i wybór obowiązuje przez cały czas jego istnienia. Jego wiadomości docierają do
	serwera w takiej postaci, w jakiej je wysłano, a serwer pieczętuje każdą w chwili, gdy dociera, i przechowuje tylko
	zapieczętowaną kopię. Serwer widzi więc treść tych wiadomości, gdy przychodzą, ale nigdy treści wiadomości
	zapieczętowanego tematu. Każdy, kto ma URL, może wysyłać do tematu: nowy URL od razu unieważnia stary. Aby taka
	aplikacja pozostała zapieczętowana od końca do końca, uruchom obok niej <code>whsp bridge</code> (<a
		class="link-quiet"
		href={siteHref('/docs/cli')}
	>
		Korzystanie z CLI
	</a>).
</p>

<h2 id="notifications">Powiadomienia</h2>
<p>
	Aby dotrzeć do telefonu lub przeglądarki, gdy ich aplikacja jest zamknięta, serwer prosi Apple, Google lub producenta
	przeglądarki o wybudzenie urządzenia. Dowiadują się, że coś przyszło i kiedy, ale nigdy co: wiadomość w środku
	pozostaje zapieczętowana, dopóki twoje urządzenie jej nie otworzy. Powiadomienia w przeglądarce są wyłączone, dopóki
	ich nie włączysz.
</p>

<h2 id="check">Sprawdź sam</h2>
<p>
	Kod źródłowy whsp jest opublikowany. <RepoLink path="docs/ARCHITECTURE.md#security-model">
		Model bezpieczeństwa
	</RepoLink>
	zawiera wszystkie szczegóły tego, co opisano powyżej, a <RepoLink path="docs/PROTOCOL.md">protokół</RepoLink> opisuje szyfrowanie,
	z wektorami testowymi, które przechodzi każdy klient.
</p>
