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
	Большинству это не нужно: whsp.dev бесплатен и может прочитать сообщения запечатанной темы не больше, чем ваш
	собственный сервер (<a class="link-quiet" href={siteHref('/docs/security')}>
		как ваши сообщения остаются приватными
	</a>). Если вам нравится держать всё у себя, это тот же сервер, что работает на whsp.dev, с вашими лимитами, для
	личного и другого некоммерческого использования.
</p>

<h2 id="need">Что понадобится</h2>
<ul>
	<li>Машина с Linux, glibc и SQLite 3.40 или новее, x64 или arm64: проверено на Debian 13 и Raspberry Pi OS</li>
	<li>Домен с HTTPS перед сервером: обратный прокси или туннель на той же машине</li>
	<li>Пока что Mac для сборки: готового сервера для скачивания ещё нет</li>
</ul>

<h2 id="install">Установка</h2>
<p>
	Из копии <RepoLink>исходного кода</RepoLink> на вашем Mac эти команды собирают сервер и веб-приложение, устанавливают их
	как службу systemd и запрашивают <code>sudo</code> на машине:
</p>
<div class="mt-3">
	<CodeBlock code={install} label="Скопировать команды установки" />
</div>
<p>
	Первая установка сервер не запускает: сначала заполните <code>/etc/whsp.env</code>, взяв за основу
	<RepoLink path="deploy/whsp.env.example">пример</RepoLink>. Сервер работает от собственного пользователя, хранит базу
	данных в <code>/var/lib/whsp</code> и слушает <code>127.0.0.1</code> для вашего прокси. Повторный запуск
	<code>push.sh</code> обновляет его, сохраняя ваши настройки и данные.
</p>

<h2 id="settings">Настройки</h2>
<TableScroll label="Основные настройки">
	<table>
		<thead>
			<tr><th scope="col">Настройка</th><th scope="col">Что делает</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td><code>false</code>, когда ваш аккаунт уже создан, чтобы больше никто не зарегистрировался</td>
			</tr>
			<tr><td><code>WHSP_MAX_TOPICS</code></td><td>Максимум тем в аккаунте: по умолчанию <code>100</code></td></tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>Максимум сообщений в день во все темы аккаунта: по умолчанию без ограничения</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TTL</code></td><td>Самый долгий срок хранения сообщения: по умолчанию <code>7d</code></td>
			</tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>Адрес вашего прокси (<code>127.0.0.1</code>), чтобы у каждого клиента были свои лимиты запросов</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>Все настройки описаны в <RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">протоколе</RepoLink>.</p>

<h2 id="use">Как пользоваться</h2>
<p>
	Зарегистрируйтесь в его веб-приложении по адресу <code>/app</code> на вашем домене, затем направьте на него CLI:
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="Скопировать команду входа" />
</div>
<p>
	Мобильные приложения пока работают с whsp.dev: выбор своего сервера в них скоро появится. Браузеры получают
	уведомления с вашего сервера так же, как с whsp.dev.
</p>

<h2 id="backups">Резервное копирование</h2>
<p>
	Сохраняйте <code>/etc/whsp.env</code> и копию базы данных, снятую во время работы сервера, но никогда не сам рабочий
	файл. От имени пользователя <code>whsp</code>:
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="Скопировать команду резервного копирования" />
</div>
