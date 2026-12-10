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
	Wysyłaj ze skryptów, crona i CI, a czytaj w terminalu. CLI działa na macOS (Apple silicon) i Linuksie (x64 i arm64);
	na Windowsie użyj aplikacji webowej albo uruchom CLI dla Linuksa w WSL.
</p>

<h2 id="install">Instalacja</h2>
<h3>macOS lub Linux z Homebrew</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Kopiuj polecenie Homebrew" /></div>
<h3>Debian i Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="Kopiuj polecenia apt" /></div>
<h3>Fedora, RHEL, Rocky Linux i AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="Kopiuj polecenia dnf" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="Kopiuj polecenie AUR" /></div>
<h3>Wszystko inne: archiwum wydania</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Kopiuj polecenia archiwum dla Linuksa" /></div>
<p>Na Macu bez Homebrew:</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="Kopiuj polecenia archiwum dla macOS" /></div>

<h2 id="sign-in">Logowanie</h2>
<p>
	<code>whsp login</code> wypisuje link i próbuje go otworzyć. Otwórz go tam, gdzie jesteś zalogowany w aplikacji
	webowej, sprawdź, czy kod się zgadza, i zatwierdź: w terminalu nie wpisujesz żadnego hasła. <code>whsp whoami</code>
	pokazuje, na jakie konto i do jakiego serwera zalogowana jest ta maszyna, a <code>whsp logout</code> ją wylogowuje.
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="Kopiuj polecenie logowania" /></div>

<h2 id="topics">Tematy</h2>
<p>
	Temat to miejsce, do którego trafiają wiadomości: jeden na kopie zapasowe, drugi na drzwi wejściowe. Tematy są w twoim
	sejfie, więc ma je każde urządzenie, na którym się zalogujesz.
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="Kopiuj polecenia tematów" />
</div>
<p>
	Wyciszony temat znika z <code>whsp sub</code> bez podanego tematu, z widoku „Wszystkie niewyciszone” w Odebranych i z powiadomień,
	na każdym urządzeniu; jego wiadomości nadal przychodzą. Usunięcie tematu kasuje jego wiadomości z serwera i sprawia, że
	jego klucze przestają działać.
</p>

<h2 id="send">Wysyłanie</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="Kopiuj polecenia wysyłania" />
</div>
<p>Bez podanej wiadomości <code>pub</code> czyta ją ze swojego wejścia.</p>
<TableScroll label="Opcje whsp pub">
	<table>
		<thead>
			<tr><th scope="col">Opcja</th><th scope="col">Co robi</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>Tytuł nad tekstem</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					Od <code>1</code> do <code>5</code> albo <code>min</code>, <code>low</code>, <code>default</code>,
					<code>high</code>, <code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>Tagi: powtórz opcję albo rozdziel je przecinkami</td></tr>
			<tr><td><code>--click</code></td><td>Link, który otwiera powiadomienie</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>Przycisk otwierający link, najwyżej trzy</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					Jak długo serwer ją przechowuje: od <code>1h</code> do <code>7d</code>, <code>3d</code>, jeśli nie podasz
					inaczej. Serwer nie przechowuje niczego dłużej, niż pozwala, a <code>pub</code> mówi, kiedy wiadomość wygaśnie.
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">Z serwera, crona lub CI</h2>
<p>
	Maszyna, która tylko wysyła, nie potrzebuje twojego konta: daj jej <strong>klucz publikacji</strong> tematu, który pozwala
	wysyłać do tego tematu, ale nie pozwala go czytać. Na swojej maszynie:
</p>
<div class="mt-3">
	<CodeBlock code="whsp topics key backups > backups.env" label="Kopiuj polecenie klucza publikacji" />
</div>
<p>
	Potem użyj pliku tam, gdzie działa zadanie: jako <code>EnvironmentFile</code> w systemd, <code>--env-file</code> w Dockerze,
	sekret w CI albo w powłoce:
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="Kopiuj polecenia dla serwera" />
</div>
<p>
	Maszyna, która tylko czyta jeden temat, na przykład ekran z alertami, dostaje zamiast tego jego klucz tajny:
	<code>whsp topics key backups --secret</code>. Trzymaj klucze w pliku lub zmiennej, a nie w wierszu poleceń, gdzie
	zostałyby w historii twojej powłoki.
</p>

<h2 id="read">Czytanie</h2>
<p>
	<code>whsp sub</code> wypisuje to, co jest zapisane, a potem czeka na nowe wiadomości. Z podanym tematem tylko ten jeden;
	bez tematu każdy niewyciszony, a każdy wiersz mówi, z którego jest.
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="Kopiuj polecenie odczytu" /></div>
<TableScroll label="Opcje whsp sub">
	<table>
		<thead>
			<tr><th scope="col">Opcja</th><th scope="col">Co robi</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>Wypisuje to, co zapisane, i kończy</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>Kończy po tylu wiadomościach</td></tr>
			<tr><td><code>--json</code></td><td>Jeden obiekt JSON na wiersz, do skryptów</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>Usuwa każdą wiadomość z serwera po wyświetleniu, dla tematu, który czyta tylko ta maszyna</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Serwer przechowuje każdą wiadomość, dopóki nie minie jej czas, dostarczoną czy nie, więc urządzenie, które było
	offline, nadrabia zaległości, gdy wróci.
</p>

<h2 id="webhooks">Aplikacje, które potrafią tylko wywołać URL</h2>
<p>
	Home Assistant, Uptime Kuma, router: wszystko, co ma ustawienie ntfy lub webhook, może wysyłać do <strong>
		tematu webhook
	</strong>. Serwer pieczętuje każdą jego wiadomość w chwili, gdy dociera (<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		jak twoje wiadomości pozostają prywatne
	</a>).
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="Kopiuj polecenia tematu webhook" />
</div>
<p>
	Aby zamiast tego temat pozostał zapieczętowany od końca do końca, uruchom <code>whsp bridge</code> obok aplikacji:
	przyjmuje format ntfy i pieczętuje każdą wiadomość na tej maszynie kluczem publikacji. Jego <RepoLink
		path="docs/BRIDGE.md"
	>
		przewodnik
	</RepoLink> zawiera szczegóły i obraz Dockera.
</p>

<h2 id="more">Serwery, logi i aktualizacje</h2>
<ul>
	<li>
		<strong>Inny serwer:</strong> <code>whsp login --server https://whsp.example.com</code> albo
		<code>WHSP_SERVER</code>; whsp.dev, jeśli nie podasz inaczej.
	</li>
	<li>
		<strong>Dlaczego polecenie się nie powiodło:</strong> <code>WHSP_LOG=debug</code> wypisuje, co zrobiło, bez kluczy i tokenów.
	</li>
	<li>
		<strong>Kody wyjścia:</strong> <code>0</code> gotowe, <code>1</code> odmowa lub brak połączenia z serwerem,
		<code>2</code> błąd w poleceniu.
	</li>
	<li>
		<strong>Aktualizacja:</strong> tak samo jak instalacja (<code>brew upgrade whsp</code>, apt, dnf, twój pomocnik
		AUR). Gdy serwer wymaga nowszego whsp, CLI o tym informuje i podaje polecenie.
	</li>
</ul>
