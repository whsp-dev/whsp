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
	대부분은 필요 없어요. whsp.dev는 무료이고, 직접 운영하는 서버와 마찬가지로 봉인된 토픽의 메시지를 읽을 수 없어요(<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		메시지가 비공개로 유지되는 방식
	</a>). 직접 운영하고 싶다면 whsp.dev가 운영하는 것과 같은 서버를 내 한도로, 개인 및 기타 비상업적 용도로 쓸 수 있어요.
</p>

<h2 id="need">필요한 것</h2>
<ul>
	<li>glibc와 SQLite 3.40 이상이 있는 x64 또는 arm64 Linux 머신. 테스트한 환경은 Debian 13과 Raspberry Pi OS예요</li>
	<li>서버 앞단에 HTTPS를 둔 도메인. 같은 머신의 리버스 프록시나 터널을 사용해요</li>
	<li>지금은 빌드할 Mac. 아직 내려받을 수 있는 미리 빌드된 서버가 없어요</li>
</ul>

<h2 id="install">설치</h2>
<p>
	Mac에 있는 <RepoLink>소스</RepoLink> 사본에서 다음 명령을 실행하면 서버와 웹 앱을 빌드하고 systemd 서비스로 설치해요. 대상
	머신에서 <code>sudo</code>를 요청해요.
</p>
<div class="mt-3">
	<CodeBlock code={install} label="설치 명령 복사" />
</div>
<p>
	처음 설치할 때는 서버가 시작되지 않아요. 먼저 <code>/etc/whsp.env</code>를 채우세요. 이 파일은
	<RepoLink path="deploy/whsp.env.example">예시</RepoLink>를 바탕으로 만들어요. 서버는 전용 사용자로 실행되고,
	데이터베이스를
	<code>/var/lib/whsp</code>에 두며, 프록시를 위해 <code>127.0.0.1</code>에서 수신해요. <code>push.sh</code>를 다시
	실행하면 설정과 데이터를 유지한 채 업데이트돼요.
</p>

<h2 id="settings">설정</h2>
<TableScroll label="주요 설정">
	<table>
		<thead>
			<tr><th scope="col">설정</th><th scope="col">기능</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td>내 계정을 만든 뒤 <code>false</code>로 설정해 다른 사람이 가입하지 못하게 해요</td>
			</tr>
			<tr><td><code>WHSP_MAX_TOPICS</code></td><td>계정 하나의 최대 토픽 수: 설정하지 않으면 <code>100</code></td></tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>한 계정의 토픽이 하루에 받는 최대 메시지 수: 설정하지 않으면 제한 없음</td>
			</tr>
			<tr><td><code>WHSP_MAX_TTL</code></td><td>메시지를 보관하는 최대 기간: 설정하지 않으면 <code>7d</code></td></tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>프록시 주소(<code>127.0.0.1</code>). 클라이언트마다 각자의 속도 제한을 받도록 해요</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>모든 설정은 <RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">프로토콜</RepoLink>에 있어요.</p>

<h2 id="use">사용하기</h2>
<p>
	도메인의 <code>/app</code>에 있는 웹 앱에서 가입한 뒤, CLI가 그 서버를 가리키게 하세요:
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="로그인 명령 복사" />
</div>
<p>
	휴대폰 앱은 지금은 whsp.dev를 사용해요. 앱에서 내 서버를 선택하는 기능은 곧 추가돼요. 브라우저는 whsp.dev에서처럼 내
	서버에서도 알림을 받아요.
</p>

<h2 id="backups">백업</h2>
<p>
	<code>/etc/whsp.env</code>와, 서버가 실행 중일 때 만든 데이터베이스 사본을 보관하세요. 사용 중인 원본 파일을 그대로
	복사하지는 마세요.
	<code>whsp</code> 사용자로:
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="백업 명령 복사" />
</div>
