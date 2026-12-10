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
	Більшості це не потрібно: whsp.dev безкоштовний і може прочитати повідомлення запечатаної теми не більше, ніж ваш
	власний сервер (<a class="link-quiet" href={siteHref('/docs/security')}>
		як ваші повідомлення лишаються приватними
	</a>). Якщо вам подобається тримати все у себе, це той самий сервер, що працює на whsp.dev, з вашими лімітами, для
	особистого та іншого некомерційного використання.
</p>

<h2 id="need">Що знадобиться</h2>
<ul>
	<li>Машина з Linux, glibc і SQLite 3.40 або новішою, x64 чи arm64: перевірено на Debian 13 і Raspberry Pi OS</li>
	<li>Домен з HTTPS перед сервером: зворотний проксі або тунель на тій самій машині</li>
	<li>Поки що Mac для збирання: готового сервера для завантаження ще немає</li>
</ul>

<h2 id="install">Встановлення</h2>
<p>
	З копії <RepoLink>вихідного коду</RepoLink> на вашому Mac ці команди збирають сервер і вебзастосунок, встановлюють їх як
	службу systemd і запитують <code>sudo</code> на машині:
</p>
<div class="mt-3">
	<CodeBlock code={install} label="Скопіювати команди встановлення" />
</div>
<p>
	Перше встановлення не запускає сервер: спочатку заповніть <code>/etc/whsp.env</code>, узявши за основу
	<RepoLink path="deploy/whsp.env.example">приклад</RepoLink>. Сервер працює від власного користувача, зберігає базу
	даних у <code>/var/lib/whsp</code> і слухає <code>127.0.0.1</code> для вашого проксі. Повторний запуск
	<code>push.sh</code>
	оновлює його, зберігаючи ваші налаштування й дані.
</p>

<h2 id="settings">Налаштування</h2>
<TableScroll label="Основні налаштування">
	<table>
		<thead>
			<tr><th scope="col">Налаштування</th><th scope="col">Що робить</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td><code>false</code>, коли ваш акаунт уже створено, щоб більше ніхто не зареєструвався</td>
			</tr>
			<tr><td><code>WHSP_MAX_TOPICS</code></td><td>Максимум тем в акаунті: за замовчуванням <code>100</code></td></tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>Максимум повідомлень на день у всі теми акаунта: за замовчуванням без обмеження</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TTL</code></td><td>
					Найдовший термін зберігання повідомлення: за замовчуванням <code>7d</code>
				</td>
			</tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>Адреса вашого проксі (<code>127.0.0.1</code>), щоб кожен клієнт мав власні ліміти запитів</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>Усі налаштування описано в <RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">протоколі</RepoLink>.</p>

<h2 id="use">Як користуватися</h2>
<p>
	Зареєструйтеся в його вебзастосунку за адресою <code>/app</code> на вашому домені, потім спрямуйте на нього CLI:
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="Скопіювати команду входу" />
</div>
<p>
	Мобільні застосунки поки що працюють із whsp.dev: вибір власного сервера в них незабаром з’явиться. Браузери отримують
	сповіщення з вашого сервера так само, як із whsp.dev.
</p>

<h2 id="backups">Резервне копіювання</h2>
<p>
	Зберігайте <code>/etc/whsp.env</code> і копію бази даних, зняту під час роботи сервера, але ніколи не сам робочий
	файл. Від імені користувача <code>whsp</code>:
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="Скопіювати команду резервного копіювання" />
</div>
