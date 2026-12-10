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
	Większość osób tego nie potrzebuje: whsp.dev jest darmowy i nie przeczyta wiadomości zapieczętowanego tematu, tak samo
	jak nie przeczytałby ich twój własny serwer (<a class="link-quiet" href={siteHref('/docs/security')}>
		jak twoje wiadomości pozostają prywatne
	</a>). Jeśli lubisz mieć własny, to ten sam serwer, na którym działa whsp.dev, z twoimi limitami, do użytku osobistego
	i innego niekomercyjnego.
</p>

<h2 id="need">Czego potrzebujesz</h2>
<ul>
	<li>
		Maszyny z Linuksem z glibc i SQLite 3.40 lub nowszym, x64 lub arm64: testowany na Debianie 13 i Raspberry Pi OS
	</li>
	<li>Domeny z HTTPS przed serwerem: reverse proxy lub tunelu na tej samej maszynie</li>
	<li>Na razie Maca, na którym go zbudujesz: nie ma jeszcze gotowego serwera do pobrania</li>
</ul>

<h2 id="install">Instalacja</h2>
<p>
	Z kopii <RepoLink>kodu źródłowego</RepoLink> na twoim Macu to polecenie buduje serwer i aplikację webową, instaluje je jako
	usługę systemd i prosi o <code>sudo</code> na maszynie:
</p>
<div class="mt-3">
	<CodeBlock code={install} label="Kopiuj polecenia instalacji" />
</div>
<p>
	Pierwsza instalacja go nie uruchamia: najpierw wypełnij <code>/etc/whsp.env</code>, utworzony na podstawie
	<RepoLink path="deploy/whsp.env.example">przykładu</RepoLink>. Serwer działa jako osobny użytkownik, trzyma bazę
	danych w
	<code>/var/lib/whsp</code> i nasłuchuje na <code>127.0.0.1</code> dla twojego proxy. Ponowne uruchomienie
	<code>push.sh</code> aktualizuje go, zachowując twoje ustawienia i dane.
</p>

<h2 id="settings">Ustawienia</h2>
<TableScroll label="Główne ustawienia">
	<table>
		<thead>
			<tr><th scope="col">Ustawienie</th><th scope="col">Co robi</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td><code>false</code>, gdy twoje konto już istnieje, żeby nikt inny się nie zarejestrował</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TOPICS</code></td>
				<td>Maksymalna liczba tematów na konto: <code>100</code>, jeśli nie ustawiono</td>
			</tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>Maksymalna liczba wiadomości, które tematy konta przyjmują dziennie: bez limitu, jeśli nie ustawiono</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TTL</code></td>
				<td>Najdłuższy czas przechowywania wiadomości: <code>7d</code>, jeśli nie ustawiono</td>
			</tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>Adres twojego proxy (<code>127.0.0.1</code>), żeby każdy klient miał własne limity żądań</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>Wszystkie ustawienia opisuje <RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">protokół</RepoLink>.</p>

<h2 id="use">Korzystanie</h2>
<p>
	Zarejestruj się w jego aplikacji webowej, pod <code>/app</code> w twojej domenie, a potem skieruj na niego CLI:
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="Kopiuj polecenie logowania" />
</div>
<p>
	Aplikacje na telefon na razie korzystają z whsp.dev: wybór własnego serwera w nich jest w drodze. Przeglądarki dostają
	powiadomienia z twojego serwera tak samo jak z whsp.dev.
</p>

<h2 id="backups">Kopie zapasowe</h2>
<p>
	Zachowuj <code>/etc/whsp.env</code> i kopię bazy danych wykonaną podczas jej działania, nigdy działający plik. Jako
	użytkownik <code>whsp</code>:
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="Kopiuj polecenie kopii zapasowej" />
</div>
