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
	Надсилайте зі скриптів, cron і CI та читайте в терміналі. CLI працює на macOS (Apple silicon) і Linux (x64 та arm64);
	у Windows користуйтеся вебзастосунком або запускайте CLI для Linux у WSL.
</p>

<h2 id="install">Встановлення</h2>
<h3>macOS або Linux з Homebrew</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Скопіювати команду для Homebrew" /></div>
<h3>Debian і Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="Скопіювати команди для apt" /></div>
<h3>Fedora, RHEL, Rocky Linux і AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="Скопіювати команди для dnf" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="Скопіювати команду для AUR" /></div>
<h3>Усе інше: архів релізу</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Скопіювати команди для архіву під Linux" /></div>
<p>На Mac без Homebrew:</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="Скопіювати команди для архіву під macOS" /></div>

<h2 id="sign-in">Вхід</h2>
<p>
	<code>whsp login</code> виводить посилання і намагається його відкрити. Відкрийте його там, де ви ввійшли у
	вебзастосунок, перевірте, що код збігається, і підтвердьте: пароль у терміналі не вводиться. <code>whsp whoami</code>
	показує, в який акаунт і на якому сервері виконано вхід на цій машині, а <code>whsp logout</code> виконує вихід.
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="Скопіювати команду входу" /></div>

<h2 id="topics">Теми</h2>
<p>
	Тема — це місце, куди надходять повідомлення: одна для резервних копій, інша для вхідних дверей. Теми зберігаються у
	вашому сховищі, тож вони є на кожному пристрої, на якому ви ввійшли.
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="Скопіювати команди для теми" />
</div>
<p>
	Заглушена тема на всіх пристроях зникає з виводу <code>whsp sub</code> без указаної теми, з розділу «Усі незаглушені» у
	Вхідних і зі сповіщень; її повідомлення все одно надходять. Видалення теми стирає її повідомлення із сервера, і її ключі
	перестають працювати.
</p>

<h2 id="send">Надсилання</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="Скопіювати команди надсилання" />
</div>
<p>Якщо повідомлення не вказано, <code>pub</code> читає його зі стандартного введення.</p>
<TableScroll label="Параметри whsp pub">
	<table>
		<thead>
			<tr><th scope="col">Параметр</th><th scope="col">Що робить</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>Заголовок над текстом</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					Від <code>1</code> до <code>5</code> або <code>min</code>, <code>low</code>, <code>default</code>,
					<code>high</code>, <code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>Теги: повторіть параметр або перелічіть їх через кому</td></tr>
			<tr><td><code>--click</code></td><td>Посилання, яке відкриває сповіщення</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>Кнопка, що відкриває посилання, не більше трьох</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					Скільки сервер зберігає повідомлення: від <code>1h</code> до <code>7d</code>, за замовчуванням
					<code>3d</code>. Сервер нічого не зберігає довше, ніж дозволяє, а <code>pub</code> повідомляє, коли термін закінчиться.
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">Із сервера, cron або CI</h2>
<p>
	Машині, яка лише надсилає, ваш акаунт не потрібен: дайте їй <strong>ключ публікації</strong> теми. З ним можна надсилати
	в цю тему, але не можна її читати. На своїй машині:
</p>
<div class="mt-3">
	<CodeBlock code="whsp topics key backups > backups.env" label="Скопіювати команду для ключа публікації" />
</div>
<p>
	Потім використайте файл там, де виконується завдання: як <code>EnvironmentFile</code> у systemd,
	<code>--env-file</code> у Docker, секрет у CI або в оболонці:
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="Скопіювати команди для сервера" />
</div>
<p>
	Машина, яка лише читає одну тему, наприклад екран, що показує попередження, натомість отримує її секретний ключ:
	<code>whsp topics key backups --secret</code>. Зберігайте ключі у файлі чи змінній, а не в командному рядку, де вони
	лишилися б в історії оболонки.
</p>

<h2 id="read">Читання</h2>
<p>
	<code>whsp sub</code> виводить збережені повідомлення, а потім чекає на нові. З указаною темою — лише її; без теми — усі
	незаглушені теми, і в кожному рядку видно, з якої вона.
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="Скопіювати команду читання" /></div>
<TableScroll label="Параметри whsp sub">
	<table>
		<thead>
			<tr><th scope="col">Параметр</th><th scope="col">Що робить</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>Вивести збережене й зупинитися</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>Зупинитися після вказаної кількості повідомлень</td></tr>
			<tr><td><code>--json</code></td><td>Один об’єкт JSON у рядку, для скриптів</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>Видаляти кожне повідомлення із сервера після показу — для теми, яку читає лише ця машина</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Сервер зберігає кожне повідомлення, доки не закінчиться його термін, доставлене воно чи ні, тож пристрій, який був
	офлайн, наздожене пропущене, коли знову під’єднається.
</p>

<h2 id="webhooks">Застосунки, які вміють лише викликати URL</h2>
<p>
	Home Assistant, Uptime Kuma, роутер: усе, де є налаштування ntfy або вебхук, може надсилати в <strong>
		тему-вебхук
	</strong>. Сервер запечатує кожне її повідомлення в мить надходження (<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		як ваші повідомлення лишаються приватними
	</a>).
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="Скопіювати команди для теми-вебхука" />
</div>
<p>
	Щоб тема натомість лишалася запечатаною наскрізним шифруванням, запустіть поруч із застосунком
	<code>whsp bridge</code>: він приймає формат ntfy і запечатує кожне повідомлення на цій машині ключем публікації.
	Подробиці та образ Docker — у його <RepoLink path="docs/BRIDGE.md">посібнику</RepoLink>.
</p>

<h2 id="more">Сервери, журнали й оновлення</h2>
<ul>
	<li>
		<strong>Інший сервер:</strong> <code>whsp login --server https://whsp.example.com</code> або
		<code>WHSP_SERVER</code>; за замовчуванням whsp.dev.
	</li>
	<li>
		<strong>Чому команда не спрацювала:</strong> <code>WHSP_LOG=debug</code> виводить, що вона робила, без ключів і токенів.
	</li>
	<li>
		<strong>Коди виходу:</strong> <code>0</code> — готово, <code>1</code> — відмова або сервер недоступний,
		<code>2</code> — помилка в команді.
	</li>
	<li>
		<strong>Оновлення:</strong> тим самим способом, яким ви встановили CLI (<code>brew upgrade whsp</code>, apt, dnf,
		ваш помічник AUR). Якщо серверу потрібна новіша версія whsp, CLI скаже про це й підкаже команду.
	</li>
</ul>
