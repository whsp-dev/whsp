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
	Отправляйте из скриптов, cron и CI и читайте в терминале. CLI работает на macOS (Apple silicon) и Linux (x64 и arm64);
	в Windows пользуйтесь веб-приложением или запускайте CLI для Linux в WSL.
</p>

<h2 id="install">Установка</h2>
<h3>macOS или Linux с Homebrew</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Скопировать команду для Homebrew" /></div>
<h3>Debian и Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="Скопировать команды для apt" /></div>
<h3>Fedora, RHEL, Rocky Linux и AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="Скопировать команды для dnf" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="Скопировать команду для AUR" /></div>
<h3>Всё остальное: архив релиза</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Скопировать команды для архива под Linux" /></div>
<p>На Mac без Homebrew:</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="Скопировать команды для архива под macOS" /></div>

<h2 id="sign-in">Вход</h2>
<p>
	<code>whsp login</code> выводит ссылку и пытается её открыть. Откройте её там, где вы вошли в веб-приложение, сверьте
	код и подтвердите: пароль в терминале не вводится. <code>whsp whoami</code> показывает, в какой аккаунт и на каком
	сервере выполнен вход на этой машине, а <code>whsp logout</code> выполняет выход.
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="Скопировать команду входа" /></div>

<h2 id="topics">Темы</h2>
<p>
	Тема — это место, куда приходят сообщения: одна для резервных копий, другая для входной двери. Темы хранятся в вашем
	хранилище, поэтому они есть на каждом устройстве, на котором вы вошли.
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="Скопировать команды для темы" />
</div>
<p>
	Заглушенная тема на всех устройствах исчезает из вывода <code>whsp sub</code> без указания темы, из раздела «Все незаглушенные»
	во входящих и из уведомлений; её сообщения по-прежнему приходят. Удаление темы стирает её сообщения с сервера, и её ключи
	перестают работать.
</p>

<h2 id="send">Отправка</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="Скопировать команды отправки" />
</div>
<p>Если сообщение не указано, <code>pub</code> читает его со стандартного ввода.</p>
<TableScroll label="Параметры whsp pub">
	<table>
		<thead>
			<tr><th scope="col">Параметр</th><th scope="col">Что делает</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>Заголовок над текстом</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					От <code>1</code> до <code>5</code> или <code>min</code>, <code>low</code>, <code>default</code>,
					<code>high</code>, <code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>Теги: повторите параметр или перечислите их через запятую</td></tr>
			<tr><td><code>--click</code></td><td>Ссылка, которую открывает уведомление</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>Кнопка, открывающая ссылку, не больше трёх</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					Сколько сервер хранит сообщение: от <code>1h</code> до <code>7d</code>, по умолчанию <code>3d</code>. Сервер
					ничего не хранит дольше, чем позволяет, а <code>pub</code> сообщает, когда срок истечёт.
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">С сервера, из cron или CI</h2>
<p>
	Машине, которая только отправляет, ваш аккаунт не нужен: дайте ей <strong>ключ публикации</strong> темы. С ним можно отправлять
	в эту тему, но нельзя её читать. На своей машине:
</p>
<div class="mt-3">
	<CodeBlock code="whsp topics key backups > backups.env" label="Скопировать команду для ключа публикации" />
</div>
<p>
	Затем используйте файл там, где выполняется задача: как <code>EnvironmentFile</code> в systemd,
	<code>--env-file</code> в Docker, секрет в CI или в оболочке:
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="Скопировать команды для сервера" />
</div>
<p>
	Машина, которая только читает одну тему, например экран с оповещениями, получает вместо этого её секретный ключ:
	<code>whsp topics key backups --secret</code>. Храните ключи в файле или переменной, а не в командной строке, где они
	остались бы в истории оболочки.
</p>

<h2 id="read">Чтение</h2>
<p>
	<code>whsp sub</code> выводит сохранённые сообщения, а затем ждёт новых. С указанной темой — только её; без темы — все незаглушенные
	темы, и в каждой строке видно, из какой она.
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="Скопировать команду чтения" /></div>
<TableScroll label="Параметры whsp sub">
	<table>
		<thead>
			<tr><th scope="col">Параметр</th><th scope="col">Что делает</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>Вывести сохранённое и остановиться</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>Остановиться после указанного числа сообщений</td></tr>
			<tr><td><code>--json</code></td><td>По одному объекту JSON в строке, для скриптов</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>Удалять каждое сообщение с сервера после показа — для темы, которую читает только эта машина</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Сервер хранит каждое сообщение, пока не истечёт его срок, доставлено оно или нет, поэтому устройство, которое было
	офлайн, наверстает пропущенное, когда снова подключится.
</p>

<h2 id="webhooks">Приложения, которые умеют только вызывать URL</h2>
<p>
	Home Assistant, Uptime Kuma, роутер: всё, где есть настройка ntfy или вебхук, может отправлять в <strong>
		тему-вебхук
	</strong>. Сервер запечатывает каждое её сообщение в момент получения (<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		как ваши сообщения остаются приватными
	</a>).
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="Скопировать команды для темы-вебхука" />
</div>
<p>
	Чтобы тема оставалась запечатанной сквозным шифрованием, запустите рядом с приложением <code>whsp bridge</code>: он
	принимает формат ntfy и запечатывает каждое сообщение на этой машине ключом публикации. Подробности и образ Docker — в
	его <RepoLink path="docs/BRIDGE.md">руководстве</RepoLink>.
</p>

<h2 id="more">Серверы, логи и обновления</h2>
<ul>
	<li>
		<strong>Другой сервер:</strong> <code>whsp login --server https://whsp.example.com</code> или
		<code>WHSP_SERVER</code>; по умолчанию whsp.dev.
	</li>
	<li>
		<strong>Почему команда не сработала:</strong> <code>WHSP_LOG=debug</code> выводит, что она делала, без ключей и токенов.
	</li>
	<li>
		<strong>Коды выхода:</strong> <code>0</code> — готово, <code>1</code> — отказ или сервер недоступен,
		<code>2</code> — ошибка в команде.
	</li>
	<li>
		<strong>Обновление:</strong> тем же способом, каким вы установили CLI (<code>brew upgrade whsp</code>, apt, dnf, ваш
		помощник AUR). Если серверу нужна более новая версия whsp, CLI скажет об этом и подскажет команду.
	</li>
</ul>
