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
	스크립트, cron, CI에서 보내고 터미널에서 읽어요. CLI는 macOS(Apple silicon)와 Linux(x64 및 arm64)에서 실행돼요.
	Windows에서는 웹 앱을 사용하거나 WSL에서 Linux용 CLI를 실행하세요.
</p>

<h2 id="install">설치</h2>
<h3>macOS 또는 Homebrew를 쓰는 Linux</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Homebrew 명령 복사" /></div>
<h3>Debian 및 Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="apt 명령 복사" /></div>
<h3>Fedora, RHEL, Rocky Linux, AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="dnf 명령 복사" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="AUR 명령 복사" /></div>
<h3>그 밖의 환경: 릴리스 아카이브</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Linux 아카이브 명령 복사" /></div>
<p>Homebrew가 없는 Mac에서는:</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="macOS 아카이브 명령 복사" /></div>

<h2 id="sign-in">로그인</h2>
<p>
	<code>whsp login</code>은 링크를 출력하고 열어 보려고 해요. 웹 앱에 로그인되어 있는 곳에서 링크를 열고, 코드가
	일치하는지 확인한 뒤 승인하세요. 터미널에 비밀번호를 입력할 일은 없어요. <code>whsp whoami</code>는 이 머신이 어느
	계정과 서버에 로그인되어 있는지 알려 주고, <code>whsp logout</code>은 이 머신을 로그아웃해요.
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="로그인 명령 복사" /></div>

<h2 id="topics">토픽</h2>
<p>
	토픽은 메시지가 가는 곳이에요. 백업용 하나, 현관문용 하나처럼 만들어요. 토픽은 금고에 보관되므로 로그인한 모든
	기기에서 쓸 수 있어요.
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="토픽 명령 복사" />
</div>
<p>
	음소거한 토픽은 모든 기기에서 토픽을 지정하지 않은 <code>whsp sub</code>, 받은 메시지의 ‘음소거 제외 전체’, 알림에서
	빠져요. 메시지는 그래도 계속 도착해요. 토픽을 삭제하면 서버에서 메시지가 삭제되고 키도 더 이상 작동하지 않아요.
</p>

<h2 id="send">보내기</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="보내기 명령 복사" />
</div>
<p>메시지를 지정하지 않으면 <code>pub</code>은 입력에서 메시지를 읽어요.</p>
<TableScroll label="whsp pub 옵션">
	<table>
		<thead>
			<tr><th scope="col">옵션</th><th scope="col">기능</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>본문 위에 표시할 제목</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					<code>1</code>부터 <code>5</code>까지, 또는 <code>min</code>, <code>low</code>, <code>default</code>,
					<code>high</code>, <code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>태그. 여러 번 쓰거나 쉼표로 구분해요</td></tr>
			<tr><td><code>--click</code></td><td>알림을 누르면 열리는 링크</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>링크를 여는 버튼, 최대 3개</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					서버가 보관하는 기간: <code>1h</code>~<code>7d</code>, 지정하지 않으면 <code>3d</code>. 서버는 허용하는
					기간보다 오래 보관하지 않으며, <code>pub</code>이 언제 만료되는지 알려 줘요.
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">서버, cron, CI에서 보내기</h2>
<p>
	보내기만 하는 머신에는 계정이 필요 없어요. 토픽의 <strong>전송 키</strong>를 주세요. 이 키로는 그 토픽에 보낼 수
	있지만 읽을 수는 없어요. 내 머신에서:
</p>
<div class="mt-3"><CodeBlock code="whsp topics key backups > backups.env" label="전송 키 명령 복사" /></div>
<p>
	그런 다음 작업이 실행되는 곳에서 이 파일을 사용하세요. systemd <code>EnvironmentFile</code>, Docker
	<code>--env-file</code>, CI 시크릿, 또는 셸에서:
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="서버용 명령 복사" />
</div>
<p>
	알림을 표시하는 화면처럼 토픽 하나를 읽기만 하는 머신에는 대신 비밀 키를 주세요:
	<code>whsp topics key backups --secret</code>. 키는 명령줄 대신 파일이나 변수에 두세요. 명령줄에 쓰면 셸 기록에
	남아요.
</p>

<h2 id="read">읽기</h2>
<p>
	<code>whsp sub</code>은 저장된 메시지를 출력한 뒤 새 메시지를 기다려요. 토픽을 지정하면 그 토픽만, 지정하지 않으면
	음소거하지 않은 모든 토픽을 보여 주며, 각 줄에 어느 토픽인지 표시해요.
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="읽기 명령 복사" /></div>
<TableScroll label="whsp sub 옵션">
	<table>
		<thead>
			<tr><th scope="col">옵션</th><th scope="col">기능</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>저장된 메시지를 출력하고 종료</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>그 수만큼 메시지를 받으면 종료</td></tr>
			<tr><td><code>--json</code></td><td>한 줄에 JSON 객체 하나, 스크립트용</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>표시한 메시지를 하나씩 서버에서 삭제, 이 머신만 읽는 토픽용</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	서버는 전달 여부와 관계없이 각 메시지를 보관 기간이 끝날 때까지 보관해요. 그래서 오프라인이었던 기기도 다시 연결되면
	놓친 메시지를 받아요.
</p>

<h2 id="webhooks">URL만 호출할 수 있는 앱</h2>
<p>
	Home Assistant, Uptime Kuma, 공유기 등 ntfy 설정이나 웹훅이 있는 것이라면 무엇이든 <strong>웹훅 토픽</strong>에 보낼
	수 있어요. 서버는 각 메시지가 도착하는 즉시 봉인해요(<a class="link-quiet" href={siteHref('/docs/security')}>
		메시지가 비공개로 유지되는 방식
	</a>).
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="웹훅 토픽 명령 복사" />
</div>
<p>
	대신 토픽을 종단간 봉인된 상태로 유지하려면 앱 옆에서 <code>whsp bridge</code>를 실행하세요. ntfy 형식을 받아 그
	머신에서 전송 키로 각 메시지를 봉인해요. 자세한 내용과 Docker 이미지는 <RepoLink path="docs/BRIDGE.md">
		가이드
	</RepoLink>에 있어요.
</p>

<h2 id="more">서버, 로그, 업데이트</h2>
<ul>
	<li>
		<strong>다른 서버:</strong> <code>whsp login --server https://whsp.example.com</code> 또는
		<code>WHSP_SERVER</code>. 지정하지 않으면 whsp.dev예요.
	</li>
	<li>
		<strong>명령이 실패한 이유:</strong> <code>WHSP_LOG=debug</code>로 무엇을 했는지 출력해요. 키나 토큰은 포함하지
		않아요.
	</li>
	<li>
		<strong>종료 코드:</strong> <code>0</code> 완료, <code>1</code> 거부되었거나 서버에 연결할 수 없음,
		<code>2</code> 명령 오류.
	</li>
	<li>
		<strong>업데이트:</strong> 설치한 방법대로 업데이트하세요(<code>brew upgrade whsp</code>, apt, dnf, AUR 헬퍼).
		서버에 더 새로운 whsp가 필요하면 CLI가 알려 주고 실행할 명령을 보여 줘요.
	</li>
</ul>
