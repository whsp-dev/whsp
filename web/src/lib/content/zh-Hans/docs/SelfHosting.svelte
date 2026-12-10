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
	大多数人并不需要：whsp.dev 是免费的，而且和你自己的服务器一样，它无法读取已封装主题的消息（<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		消息如何保持私密
	</a>）。如果你喜欢自己运行，它就是 whsp.dev 运行的同一个服务器，限额由你设定，可用于个人及其他非商业用途。
</p>

<h2 id="need">所需条件</h2>
<ul>
	<li>
		一台装有 glibc 和 SQLite 3.40 或更高版本的 Linux 机器，x64 或 arm64：已在 Debian 13 和 Raspberry Pi OS 上测试过
	</li>
	<li>一个在服务器前端提供 HTTPS 的域名：使用同一台机器上的反向代理或隧道</li>
	<li>目前还需要一台用于构建的 Mac：暂时还没有可直接下载的服务器</li>
</ul>

<h2 id="install">安装</h2>
<p>
	在你 Mac 上的一份<RepoLink>源代码</RepoLink>副本中运行以下命令，即可构建服务器和网页应用，将其安装为 systemd
	服务，并在目标机器上请求 <code>sudo</code>：
</p>
<div class="mt-3">
	<CodeBlock code={install} label="复制安装命令" />
</div>
<p>
	首次安装不会启动服务器：请先填写 <code>/etc/whsp.env</code>，它根据<RepoLink path="deploy/whsp.env.example">
		示例
	</RepoLink>创建。服务器以独立的用户运行，数据库保存在 <code>/var/lib/whsp</code>，并在 <code>127.0.0.1</code>
	上监听，供你的代理使用。再次运行 <code>push.sh</code> 即可更新，你的设置和数据都会保留。
</p>

<h2 id="settings">设置</h2>
<TableScroll label="主要设置">
	<table>
		<thead>
			<tr><th scope="col">设置</th><th scope="col">作用</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td>创建好自己的账户后设为 <code>false</code>，这样其他人就无法注册</td>
			</tr>
			<tr><td><code>WHSP_MAX_TOPICS</code></td><td>每个账户最多可拥有的主题数：未设置时为 <code>100</code></td></tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>一个账户的主题每天最多接收的消息数：未设置时不限</td>
			</tr>
			<tr><td><code>WHSP_MAX_TTL</code></td><td>消息的最长保留时长：未设置时为 <code>7d</code></td></tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>你的代理地址（<code>127.0.0.1</code>），使每个客户端都有各自的速率限制</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>所有设置都在<RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">协议文档</RepoLink>中。</p>

<h2 id="use">开始使用</h2>
<p>
	在你域名的 <code>/app</code> 处的网页应用中注册，然后让 CLI 指向它：
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="复制登录命令" />
</div>
<p>
	手机应用目前使用 whsp.dev：在应用中选择自己服务器的功能即将推出。浏览器从你的服务器接收通知，和从 whsp.dev
	接收时一样。
</p>

<h2 id="backups">备份</h2>
<p>
	保留 <code>/etc/whsp.env</code> 以及在服务器运行期间制作的数据库副本，切勿直接复制正在使用的数据库文件。以
	<code>whsp</code> 用户身份运行：
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="复制备份命令" />
</div>
