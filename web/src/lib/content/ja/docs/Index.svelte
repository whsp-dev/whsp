<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<!-- eslint-disable svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section, and the link sits right after 。 with no space. -->
<p>
	whsp
	は、作業をするマシンから持ち歩くデバイスへ通知を届けます。通知は封印されているため、間にあるサーバーには読めません。<a
		class="link-quiet"
		href={quickStart}
	>
		クイックスタート
	</a>は初めての方向けで、2 分で終わります。アカウントを作成し、CLI を導入し、最初のメッセージを送ります。
</p>
<!-- eslint-enable svelte/no-navigation-without-resolve -->

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}>
			<strong>CLI を使う</strong>
		</a>：インストール、マシンのサインイン、トピックの作成、スクリプト・cron・CI
		からの送信、ターミナルでの受信を説明します。
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>自分のサーバーを動かす</strong></a>：whsp.dev
		と同じサーバーを、自分の Linux マシンで、自分で決めた上限で動かします。
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}>
			<strong>メッセージが非公開に保たれる仕組み</strong>
		</a>：何がどこで封印されるのか、サーバーに見えるものと決して見えないものを、わかりやすく説明します。
	</li>
</ul>
