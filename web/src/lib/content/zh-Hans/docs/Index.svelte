<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<!-- eslint-disable svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section, and the link sits right after 。 with no space. -->
<p>
	whsp 把通知从执行任务的机器发送到你随身携带的设备上，并且全程封装，中间的服务器无法读取。<a
		class="link-quiet"
		href={quickStart}
	>
		快速开始
	</a>适合第一次使用的你，只需两分钟：创建账户、安装 CLI、发送第一条消息。
</p>
<!-- eslint-enable svelte/no-navigation-without-resolve -->

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}>
			<strong>使用 CLI</strong>
		</a>：安装、在机器上登录、创建主题、从脚本、cron 和 CI 发送，以及在终端中阅读。
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>运行自己的服务器</strong></a>：在你自己的 Linux
		机器上运行与 whsp.dev 相同的服务器，并设置你自己的限额。
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}>
			<strong>消息如何保持私密</strong>
		</a>：用简单的话说明什么在哪里被封装，服务器能看到什么、永远看不到什么。
	</li>
</ul>
