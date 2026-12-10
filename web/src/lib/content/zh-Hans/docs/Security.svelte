<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// The security model in plain words. Every fact here comes from docs/ARCHITECTURE.md (Security model) and docs/PROTOCOL.md:
	// change this page with them, and with the privacy policy, which says the same for whsp.dev.
</script>

<p>
	消息在发送它的机器上封装，只在你的设备上打开。中间的服务器，无论是 whsp.dev
	还是你自己的服务器，存储和转发的都是它无法打开的内容。
</p>

<h2 id="sealed">在发送处封装</h2>
<p>
	每个主题都有自己的一对密钥。<code>whsp pub</code> 在消息离开机器之前用主题的公钥将其封装；只有主题的秘密密钥能打开它，而这把密钥保存在你设备上的保险库中。服务器收到的是一个信封：发往哪个主题、有多紧急、要保留多久，以及它无法读取的字节。
</p>

<h2 id="server">服务器能看到什么</h2>
<TableScroll label="服务器能看到和永远看不到的内容">
	<table>
		<thead>
			<tr><th scope="col">服务器能看到</th><th scope="col">它永远看不到</th></tr>
		</thead>
		<tbody>
			<tr><td>哪些主题属于你（以 ID 形式）</td><td>你的主题名称</td></tr>
			<tr>
				<td>每条消息的到达时间、大小、优先级以及保留时长</td>
				<td>已封装主题的消息内容</td>
			</tr>
			<tr>
				<td>你的电子邮箱，以及每台设备的添加时间和最后活跃时间</td>
				<td>你的密码、恢复密钥或设备名称</td>
			</tr>
			<tr><td>你的设备连接时使用的地址</td><td>任何能打开消息或保险库的密钥</td></tr>
		</tbody>
	</table>
</TableScroll>
<p>
	这是有意的设计：优先级放在外面，好让紧急消息优先送达；保留时长放在外面，好让服务器知道何时删除。如果主题的时间规律可能透露的信息对你很重要，就把它拆分成两个主题。
</p>

<h2 id="password">你的密码和密钥</h2>
<p>
	你的密码永远不会离开你的设备。它在设备上被转换成两把密钥：一把用来证明是你本人，另一把用来解锁你的<strong>
		保险库
	</strong>，其中加密保存着你的主题名称和密钥。服务器存储保险库但无法打开它，因此你在新设备上登录时就能获得所有主题。
</p>
<p>
	注册时向你显示的<strong>
		恢复密钥
	</strong>可以打开同一个保险库。请妥善保存：如果你忘记了密码，它能让你重新进入，且不丢失任何内容。两者都没有的话，任何人都无法打开你的保险库，包括我们。
</p>
<p>
	登录 CLI 同样不需要在终端中输入密码：<code>whsp login</code> 会显示一个链接，你批准后，已登录的网页应用会把会话封装给那一台机器。
</p>

<h2 id="machines">给机器用的密钥</h2>
<p>
	服务器或 cron 任务不需要你的账户。给它一个主题的<strong>发送密钥</strong>（<code>
		whsp_pub_…
	</code>）：它只能向该主题发送，别无他用。如果密钥泄露，别人可以向该主题发送，但无法读取它或其他任何内容；删除该主题，新建一个，再把新密钥交给机器。
</p>

<h2 id="webhooks">Webhook 主题</h2>
<p>
	有些应用只能调用 URL。为此，你可以把主题设为 <strong>
		Webhook 主题
	</strong>，这是在添加主题时做出的选择，之后无法更改。它的消息以发送时的原样到达服务器，服务器在每条消息到达的那一刻将其封装，只保留封装后的副本。因此，服务器在这些消息进入时确实能看到其内容，但永远看不到已封装主题的内容。任何拥有该
	URL 的人都可以向该主题发送：生成新 URL 后，旧 URL 会立即失效。如果想让这类应用保持端到端封装，可以在它旁边运行
	<code>whsp bridge</code>（<a class="link-quiet" href={siteHref('/docs/cli')}>使用 CLI</a>）。
</p>

<h2 id="notifications">通知</h2>
<p>
	为了在应用关闭时送达手机或浏览器，服务器会请求 Apple、Google
	或浏览器厂商将其唤醒。它们只知道有内容到达以及到达时间，永远不知道内容是什么：里面的消息在你的设备打开之前一直保持封装。浏览器中的通知默认关闭，直到你开启。
</p>

<h2 id="check">自己验证</h2>
<p>
	whsp 的源代码是公开的。<RepoLink path="docs/ARCHITECTURE.md#security-model">
		安全模型
	</RepoLink>包含上述所有细节，<RepoLink path="docs/PROTOCOL.md">
		协议
	</RepoLink>则说明加密方式，并附有每个客户端都会通过的测试向量。
</p>
