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
	ほとんどの人には必要ありません。whsp.dev
	は無料で、封印済みトピックのメッセージを読めないのは自分のサーバーと変わりません（<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		メッセージが非公開に保たれる仕組み
	</a>）。自分で運用したい場合は、whsp.dev
	と同じサーバーを、自分で決めた上限で、個人利用やその他の非商用目的に使えます。
</p>

<h2 id="need">必要なもの</h2>
<ul>
	<li>
		glibc と SQLite 3.40 以降を備えた、x64 または arm64 の Linux マシン。動作確認しているのは Debian 13 と Raspberry Pi
		OS です
	</li>
	<li>サーバーの前段で HTTPS を提供するドメイン。同じマシン上のリバースプロキシかトンネルを使います</li>
	<li>今のところ、ビルド用の Mac。ダウンロードできるビルド済みのサーバーはまだありません</li>
</ul>

<h2 id="install">インストール</h2>
<p>
	Mac 上にある<RepoLink>ソース</RepoLink>のコピーから次のコマンドを実行すると、サーバーとウェブアプリをビルドし、systemd
	サービスとしてインストールします。対象のマシンでは <code>sudo</code> を求められます。
</p>
<div class="mt-3">
	<CodeBlock code={install} label="インストールコマンドをコピー" />
</div>
<p>
	初回のインストールではサーバーは起動しません。先に <code>/etc/whsp.env</code>
	を記入してください。このファイルは<RepoLink path="deploy/whsp.env.example">
		サンプル
	</RepoLink>から作成します。サーバーは専用のユーザーで動作し、データベースを <code>/var/lib/whsp</code>
	に置き、プロキシ向けに <code>127.0.0.1</code> で待ち受けます。<code>push.sh</code> をもう一度実行すると、設定とデータを残したまま更新されます。
</p>

<h2 id="settings">設定</h2>
<TableScroll label="主な設定">
	<table>
		<thead>
			<tr><th scope="col">設定</th><th scope="col">動作</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td>自分のアカウントを作成したら <code>false</code> にして、ほかの人が新規登録できないようにします</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TOPICS</code></td><td>1 アカウントあたりのトピック数の上限。未設定なら <code>100</code></td>
			</tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>1 アカウントのトピックが 1 日に受け取るメッセージ数の上限。未設定なら無制限</td>
			</tr>
			<tr><td><code>WHSP_MAX_TTL</code></td><td>メッセージを保持する最長期間。未設定なら <code>7d</code></td></tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>プロキシのアドレス（<code>127.0.0.1</code>）。クライアントごとに個別のレート制限がかかるようにします</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>すべての設定は<RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">プロトコル</RepoLink>に記載されています。</p>

<h2 id="use">使い始める</h2>
<p>
	ドメインの <code>/app</code> にあるウェブアプリで新規登録し、CLI の接続先をそのサーバーにします：
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="サインインコマンドをコピー" />
</div>
<p>
	スマートフォンのアプリは今のところ whsp.dev
	を使います。アプリで自分のサーバーを選べるようになる予定です。ブラウザーは、whsp.dev
	と同じように自分のサーバーからも通知を受け取れます。
</p>

<h2 id="backups">バックアップ</h2>
<p>
	<code>/etc/whsp.env</code>
	と、稼働中に取得したデータベースのコピーを保管してください。稼働中のファイルそのものをコピーしてはいけません。<code>
		whsp
	</code> ユーザーとして：
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="バックアップコマンドをコピー" />
</div>
