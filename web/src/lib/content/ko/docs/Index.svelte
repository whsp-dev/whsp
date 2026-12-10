<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<p>
	whsp는 작업을 하는 머신에서 늘 들고 다니는 기기로 알림을 보내요. 알림은 봉인되어 있어서 중간의 서버는 읽을 수 없어요.
	처음이세요? <!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section. -->
	<a class="link-quiet" href={quickStart}>빠른 시작</a>은 2분이면 돼요. 계정을 만들고, CLI를 설치하고, 첫 메시지를
	보내요.
</p>

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}><strong>CLI 사용하기</strong></a>: 설치, 머신 로그인, 토픽
		만들기, 스크립트·cron·CI에서 보내기, 터미널에서 읽기를 다뤄요.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>직접 서버 운영하기</strong></a>: whsp.dev가
		운영하는 것과 같은 서버를 내 Linux 머신에서 내 한도로 운영해요.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}><strong>메시지가 비공개로 유지되는 방식</strong></a>: 무엇이
		어디서 봉인되는지, 서버가 보는 것과 절대 보지 못하는 것을 쉬운 말로 설명해요.
	</li>
</ul>
