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
	从脚本、cron 和 CI 发送，并在终端中阅读。CLI 可在 macOS（Apple 芯片）和 Linux（x64 和 arm64）上运行；在 Windows
	上，请使用网页应用，或在 WSL 中运行 Linux 版 CLI。
</p>

<h2 id="install">安装</h2>
<h3>macOS，或使用 Homebrew 的 Linux</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="复制 Homebrew 命令" /></div>
<h3>Debian 和 Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="复制 apt 命令" /></div>
<h3>Fedora、RHEL、Rocky Linux 和 AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="复制 dnf 命令" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="复制 AUR 命令" /></div>
<h3>其他系统：发布归档包</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="复制 Linux 归档包命令" /></div>
<p>在没有 Homebrew 的 Mac 上：</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="复制 macOS 归档包命令" /></div>

<h2 id="sign-in">登录</h2>
<p>
	<code>whsp login</code>
	会输出一个链接并尝试打开它。在已登录网页应用的地方打开该链接，核对确认码是否一致，然后批准：无需在终端中输入密码。<code>
		whsp whoami
	</code>
	显示这台机器登录的是哪个账户和服务器，<code>whsp logout</code> 则让它退出登录。
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="复制登录命令" /></div>

<h2 id="topics">主题</h2>
<p>主题是消息的去处：比如一个用于备份，一个用于前门。主题保存在你的保险库中，因此你登录的每台设备上都有。</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="复制主题命令" />
</div>
<p>
	静音后，该主题会在所有设备上被排除在不指定主题的 <code>
		whsp sub
	</code>、收件箱的“所有未静音”和通知之外；它的消息仍会送达。删除主题会从服务器删除它的消息，其密钥也随之失效。
</p>

<h2 id="send">发送</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="复制发送命令" />
</div>
<p>不提供消息时，<code>pub</code> 会从输入中读取。</p>
<TableScroll label="whsp pub 的选项">
	<table>
		<thead>
			<tr><th scope="col">选项</th><th scope="col">作用</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>显示在正文上方的标题</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					<code>1</code> 到 <code>5</code>，或 <code>min</code>、<code>low</code>、<code>default</code>、<code>
						high
					</code>、<code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>标签：可重复使用，或用逗号分隔</td></tr>
			<tr><td><code>--click</code></td><td>点击通知时打开的链接</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>打开链接的按钮，最多三个</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					服务器保留它的时长：<code>1h</code> 到 <code>7d</code>，未指定时为
					<code>3d</code>。服务器不会保留超过其允许的时长，<code>pub</code> 会告诉你何时到期。
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">从服务器、cron 或 CI 发送</h2>
<p>
	只发送消息的机器不需要你的账户：给它该主题的<strong>发送密钥</strong>，它能向该主题发送，但无法读取。在你的机器上：
</p>
<div class="mt-3"><CodeBlock code="whsp topics key backups > backups.env" label="复制发送密钥命令" /></div>
<p>
	然后在运行任务的地方使用该文件：systemd 的 <code>EnvironmentFile</code>、Docker 的 <code>--env-file</code>、CI
	机密，或在 shell 中：
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="复制服务器上的命令" />
</div>
<p>
	只读取一个主题的机器（例如显示告警的屏幕）则改为获取它的秘密密钥：<code>
		whsp topics key backups --secret
	</code>。请把密钥保存在文件或变量中，不要写在命令行里，否则会留在 shell 的历史记录中。
</p>

<h2 id="read">阅读</h2>
<p>
	<code>whsp sub</code> 会先输出已存储的消息，然后等待新消息。指定主题时只显示该主题；不指定时显示所有未静音的主题，每行注明来自哪个主题。
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="复制阅读命令" /></div>
<TableScroll label="whsp sub 的选项">
	<table>
		<thead>
			<tr><th scope="col">选项</th><th scope="col">作用</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>输出已存储的消息，然后停止</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>收到指定数量的消息后停止</td></tr>
			<tr><td><code>--json</code></td><td>每行一个 JSON 对象，供脚本使用</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>每条消息显示后即从服务器删除，适用于只有这台机器读取的主题</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>无论是否已送达，服务器都会保留每条消息，直到其保留时长用完，因此离线的设备重新上线后可以补收消息。</p>

<h2 id="webhooks">只能调用 URL 的应用</h2>
<p>
	Home Assistant、Uptime Kuma、路由器：任何带有 ntfy 设置或 Webhook 的东西都可以向 <strong>
		Webhook 主题
	</strong>发送。服务器会在每条消息到达时将其封装（<a class="link-quiet" href={siteHref('/docs/security')}>
		消息如何保持私密
	</a>）。
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="复制 Webhook 主题命令" />
</div>
<p>
	如果想让主题保持端到端封装，可以改为在该应用旁边运行 <code>whsp bridge</code>：它接受 ntfy
	的格式，并在那台机器上用发送密钥封装每条消息。它的<RepoLink path="docs/BRIDGE.md">指南</RepoLink>里有详细说明和 Docker
	镜像。
</p>

<h2 id="more">服务器、日志和更新</h2>
<ul>
	<li>
		<strong>其他服务器：</strong><code>whsp login --server https://whsp.example.com</code>，或
		<code>WHSP_SERVER</code>；未指定时为 whsp.dev。
	</li>
	<li>
		<strong>命令为何失败：</strong><code>WHSP_LOG=debug</code> 会输出它做了什么，不含任何密钥或令牌。
	</li>
	<li>
		<strong>退出码：</strong><code>0</code> 完成，<code>1</code> 被拒绝或无法连接服务器，<code>2</code> 命令有误。
	</li>
	<li>
		<strong>更新：</strong>按你安装时的方式更新（<code>brew upgrade whsp</code>、apt、dnf、你的 AUR
		助手）。当服务器需要更新版本的 whsp 时，CLI 会提示并给出命令。
	</li>
</ul>
