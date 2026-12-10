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
	スクリプトや cron、CI から送信し、ターミナルで読めます。CLI は macOS（Apple シリコン）と Linux（x64 と
	arm64）で動作します。Windows では、ウェブアプリを使うか、WSL で Linux 版の CLI を実行してください。
</p>

<h2 id="install">インストール</h2>
<h3>macOS、または Homebrew を使う Linux</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Homebrew のコマンドをコピー" /></div>
<h3>Debian と Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="apt のコマンドをコピー" /></div>
<h3>Fedora、RHEL、Rocky Linux、AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="dnf のコマンドをコピー" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="AUR のコマンドをコピー" /></div>
<h3>その他：リリースアーカイブ</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Linux 用アーカイブのコマンドをコピー" /></div>
<p>Homebrew のない Mac では：</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="macOS 用アーカイブのコマンドをコピー" /></div>

<h2 id="sign-in">サインイン</h2>
<p>
	<code>whsp login</code>
	はリンクを出力し、そのリンクを開こうとします。ウェブアプリにサインインしている環境でリンクを開き、コードが一致することを確認して承認してください。ターミナルでパスワードを入力することはありません。<code>
		whsp whoami
	</code>
	はこのマシンがどのアカウントとサーバーにサインインしているかを表示し、<code>whsp logout</code> はサインアウトします。
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="サインインコマンドをコピー" /></div>

<h2 id="topics">トピック</h2>
<p>
	トピックはメッセージの届け先です。バックアップ用に 1 つ、玄関用に 1
	つ、というように作ります。トピックは保管庫に保存されるため、サインインしたすべてのデバイスで使えます。
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="トピックコマンドをコピー" />
</div>
<p>
	ミュートしたトピックは、すべてのデバイスで、トピックを指定しない <code>
		whsp sub
	</code>、受信トレイの「ミュート中を除くすべて」、通知から除外されます。メッセージ自体は引き続き届きます。トピックを削除すると、そのメッセージはサーバーから削除され、キーも使えなくなります。
</p>

<h2 id="send">送信</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="送信コマンドをコピー" />
</div>
<p>メッセージを指定しない場合、<code>pub</code> は入力から読み取ります。</p>
<TableScroll label="whsp pub のオプション">
	<table>
		<thead>
			<tr><th scope="col">オプション</th><th scope="col">動作</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>本文の上に表示するタイトル</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					<code>1</code>～<code>5</code>、または <code>min</code>、<code>low</code>、<code>default</code>、<code>
						high
					</code>、<code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>タグ。繰り返し指定するか、カンマで区切ります</td></tr>
			<tr><td><code>--click</code></td><td>通知から開くリンク</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>リンクを開くボタン。最大 3 つ</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					サーバーが保持する期間：<code>1h</code>～<code>7d</code>。指定しなければ <code>3d</code>
					です。サーバーは許可する期間より長くは保持せず、<code>pub</code> は期限がいつ切れるかを表示します。
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">サーバー、cron、CI から</h2>
<p>
	送信するだけのマシンにアカウントは不要です。トピックの<strong>
		送信キー
	</strong>を渡してください。このキーではそのトピックに送信できますが、読むことはできません。お使いのマシンで：
</p>
<div class="mt-3"><CodeBlock code="whsp topics key backups > backups.env" label="送信キーコマンドをコピー" /></div>
<p>
	次に、ジョブを実行する場所でそのファイルを使います。systemd の <code>EnvironmentFile</code>、Docker の
	<code>--env-file</code>、CI のシークレット、またはシェルでは：
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="サーバー用のコマンドをコピー" />
</div>
<p>
	アラートを表示する画面のように、1 つのトピックを読むだけのマシンには、代わりに秘密キーを渡します：<code>
		whsp topics key backups --secret
	</code>。キーはコマンドラインではなく、ファイルや変数に入れておいてください。コマンドラインに書くとシェルの履歴に残ります。
</p>

<h2 id="read">受信</h2>
<p>
	<code>whsp sub</code> は保存されているメッセージを表示してから、新しいメッセージを待ちます。トピックを指定するとそのトピックだけを、指定しなければミュートしていないすべてのトピックを表示し、各行にどのトピックかを示します。
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="受信コマンドをコピー" /></div>
<TableScroll label="whsp sub のオプション">
	<table>
		<thead>
			<tr><th scope="col">オプション</th><th scope="col">動作</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>保存されているメッセージを表示して終了</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>指定した件数のメッセージで終了</td></tr>
			<tr><td><code>--json</code></td><td>1 行に 1 つの JSON オブジェクト。スクリプト向け</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>表示したメッセージを順にサーバーから削除。このマシンだけが読むトピック向け</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	サーバーは、配信済みかどうかにかかわらず、期限が切れるまで各メッセージを保持します。そのため、オフラインだったデバイスも、戻ってきたときに受け取りそびれたメッセージに追いつけます。
</p>

<h2 id="webhooks">URL を呼び出すことしかできないアプリ</h2>
<p>
	Home Assistant、Uptime Kuma、ルーターなど、ntfy の設定や Webhook があるものなら何でも <strong>
		Webhook トピック
	</strong>に送信できます。サーバーは届いた各メッセージをその場で封印します（<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		メッセージが非公開に保たれる仕組み
	</a>）。
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="Webhook トピックのコマンドをコピー" />
</div>
<p>
	代わりにトピックをエンドツーエンドで封印したままにするには、アプリと同じ場所で <code>whsp bridge</code>
	を実行します。ntfy の形式を受け取り、そのマシン上で送信キーを使って各メッセージを封印します。詳細と Docker イメージは<RepoLink
		path="docs/BRIDGE.md"
	>
		ガイド
	</RepoLink>にあります。
</p>

<h2 id="more">サーバー、ログ、アップデート</h2>
<ul>
	<li>
		<strong>別のサーバー：</strong><code>whsp login --server https://whsp.example.com</code>、または
		<code>WHSP_SERVER</code>。指定しなければ whsp.dev です。
	</li>
	<li>
		<strong>コマンドが失敗した理由：</strong><code>WHSP_LOG=debug</code> で実行内容が表示されます。キーやトークンは含まれません。
	</li>
	<li>
		<strong>終了コード：</strong><code>0</code> 成功、<code>1</code>
		拒否された、またはサーバーに接続できなかった、<code>2</code> コマンドの誤り。
	</li>
	<li>
		<strong>アップデート：</strong>インストールしたときと同じ方法で行います（<code>
			brew upgrade whsp
		</code>、apt、dnf、AUR ヘルパー）。サーバーがより新しい whsp を必要とする場合は、CLI
		がそのことを伝え、実行するコマンドを示します。
	</li>
</ul>
